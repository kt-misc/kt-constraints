@file:OptIn(io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi::class)

package io.github.gciatto.ktconstraints.solve.highs

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.linear.LinearProgram
import io.github.gciatto.ktconstraints.solve.linear.LinearRelation
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.linear.approximate
import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointOutcome
import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointRun
import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointStatus
import io.github.gciatto.ktconstraints.solve.spi.exception.BackendExecutionException
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

/**
 * One HiGHS Wasm run. Node owns a terminable worker; browsers run synchronously with the engine time limit.
 */
internal class JsHighsRun(
    private val highs: dynamic,
) : FloatingPointRun {
    private var interrupted = false
    private val worker =
        if (js(
                "typeof process !== 'undefined' && process.versions && !!process.versions.node",
            ) as Boolean
        ) {
            NodeHighsWorker()
        } else {
            null
        }

    override suspend fun run(
        program: QuadraticProgram,
        timeoutMillis: Long?,
    ): FloatingPointOutcome {
        val started = TimeSource.Monotonic.markNow()
        if (interrupted) return FloatingPointOutcome(FloatingPointStatus.INTERRUPTED, null)
        val linear = program.linear
        val hessian = program.objective?.hessian.orEmpty()
        val input = data(linear)
        if (hessian.isNotEmpty()) input.hessian = hessian(program.columns.size, hessian)
        val options: dynamic = js("({output_flag: false, mip_rel_gap: 0, mip_abs_gap: 0})")
        val remaining = timeoutMillis?.let { (it - started.elapsedNow().inWholeMilliseconds).coerceAtLeast(0) }
        remaining?.let { options.time_limit = it / MILLIS_PER_SECOND }
        return when {
            remaining == 0L -> FloatingPointOutcome(FloatingPointStatus.TIME_LIMIT, null)
            worker == null -> runInline(program, input, options)
            else -> runWorker(worker, program, input, options, remaining)
        }
    }

    private suspend fun runWorker(
        owned: NodeHighsWorker,
        program: QuadraticProgram,
        input: dynamic,
        options: dynamic,
        timeoutMillis: Long?,
    ): FloatingPointOutcome {
        val result =
            if (timeoutMillis == null) {
                owned.solve(input, options)
            } else {
                withTimeoutOrNull(timeoutMillis) { owned.solve(input, options) }
            }
        if (result == null) {
            return FloatingPointOutcome(if (interrupted) FloatingPointStatus.INTERRUPTED else FloatingPointStatus.TIME_LIMIT, null)
        }
        val status = (result.status as Number).toInt()
        val values = result.values
        return FloatingPointOutcome(
            HighsStatus.of(status),
            if (values == null) null else List(program.columns.size) { (values[it] as Number).toDouble() },
            "HiGHS model status $status",
        )
    }

    private fun runInline(
        program: QuadraticProgram,
        input: dynamic,
        options: dynamic,
    ): FloatingPointOutcome {
        val model: dynamic = highs.createModel(input)
        try {
            model.options.set(options)
            model.run()
            val status = (model.getModelStatus() as Number).toInt()
            val primal = (model.info.get("primal_solution_status") as Number).toInt()
            val values =
                if (primal == SOLUTION_FEASIBLE || status == HighsStatus.MODEL_EMPTY) {
                    if (program.columns.isEmpty()) {
                        emptyList()
                    } else {
                        val found: dynamic = model.getSolution().colValue
                        List(program.columns.size) { (found[it] as Number).toDouble() }
                    }
                } else {
                    null
                }
            return FloatingPointOutcome(HighsStatus.of(status), values, "HiGHS model status $status")
        } finally {
            model.dispose()
        }
    }

    override fun interrupt() {
        interrupted = true
        worker?.interrupt()
    }

    /** The program as highs' structured input, row-wise; strict rows never reach floating-point routes. */
    private fun data(program: LinearProgram): dynamic {
        val infinity = (highs.infinity as Number).toDouble()
        val starts = mutableListOf(0)
        val indices = mutableListOf<Int>()
        val values = mutableListOf<Double>()
        val rowLower = mutableListOf<Double>()
        val rowUpper = mutableListOf<Double>()
        for (row in program.rows) {
            if (row.relation == LinearRelation.LESS) throw BackendExecutionException("Strict rows are rejected during support")
            val rhs = approximate(row.rhs)
            rowLower += if (row.relation == LinearRelation.EQUAL) rhs else -infinity
            rowUpper += rhs
            row.terms.forEach { (i, c) ->
                indices += i
                values += approximate(c)
            }
            starts += indices.size
        }
        val cost = DoubleArray(program.columns.size)
        program.objective?.terms?.forEach { (i, c) -> cost[i] = approximate(c) }
        val goal = program.objective
        val data: dynamic = js("({})")
        data.numCols = program.columns.size
        data.numRows = program.rows.size
        data.sense = if (goal?.maximize == true) highs.constants.objectiveSense.maximize else highs.constants.objectiveSense.minimize
        data.offset = goal?.let { approximate(it.constant) } ?: 0.0
        data.colCost = cost.toTypedArray()
        data.colLower = program.columns.map { column -> column.lower?.let { approximate(it) } ?: -infinity }.toTypedArray()
        data.colUpper = program.columns.map { column -> column.upper?.let { approximate(it) } ?: infinity }.toTypedArray()
        data.rowLower = rowLower.toTypedArray()
        data.rowUpper = rowUpper.toTypedArray()
        val matrix: dynamic = js("({format: 'csr'})")
        matrix.numRows = program.rows.size
        matrix.numCols = program.columns.size
        matrix.starts = starts.toTypedArray()
        matrix.indices = indices.toTypedArray()
        matrix.values = values.toTypedArray()
        data.matrix = matrix
        data.integrality = program.columns.map { if (it.integer) 1 else 0 }.toTypedArray()
        return data
    }

    /** The upper triangle keyed `(i, j)`, `i ≤ j`, is the lower triangle by columns: column `i` holds rows `j`. */
    private fun hessian(
        dimension: Int,
        upper: Map<Pair<Int, Int>, Rational>,
    ): dynamic {
        val columns = upper.entries.groupBy({ it.key.first }, { it.key.second to approximate(it.value) })
        val starts = mutableListOf(0)
        val indices = mutableListOf<Int>()
        val values = mutableListOf<Double>()
        for (column in 0 until dimension) {
            columns[column].orEmpty().sortedBy { it.first }.forEach { (row, value) ->
                indices += row
                values += value
            }
            starts += indices.size
        }
        val result: dynamic = js("({format: 'triangular'})")
        result.dimension = dimension
        result.starts = starts.toTypedArray()
        result.indices = indices.toTypedArray()
        result.values = values.toTypedArray()
        return result
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1000.0
        const val SOLUTION_FEASIBLE = 2
    }
}
