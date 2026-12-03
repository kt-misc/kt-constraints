@file:OptIn(io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi::class)

package io.github.gciatto.ktconstraints.solve.highs

import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.linear.LinearProgram
import io.github.gciatto.ktconstraints.solve.linear.LinearRelation
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.linear.approximate
import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointOutcome
import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointRun
import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointStatus
import io.github.gciatto.ktconstraints.solve.spi.exception.BackendExecutionException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** One blocking HiGHS C API run on an IO thread; its interrupt flag is polled by HiGHS' interrupt callbacks. */
internal class JvmHighsRun(
    private val api: HighsCapi,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : FloatingPointRun {
    private val interrupted = AtomicBoolean(false)
    private val callback =
        HighsInterruptCallback { _, _, _, input, _ ->
            if (interrupted.get()) input?.setInt(0, 1)
        }

    override suspend fun run(
        program: QuadraticProgram,
        timeoutMillis: Long?,
    ): FloatingPointOutcome =
        coroutineScope {
            val started = TimeSource.Monotonic.markNow()
            val task =
                async(dispatcher) {
                    val thread = Thread.currentThread()
                    val previous = thread.name
                    try {
                        thread.name = "kt-constraints-highs"
                        solve(program.linear, program.objective?.hessian.orEmpty(), timeoutMillis, started)
                    } finally {
                        thread.name = previous
                    }
                }
            try {
                task.await()
            } catch (cancelled: CancellationException) {
                interrupt()
                throw cancelled
            }
        }

    override fun interrupt() {
        interrupted.set(true)
    }

    private fun solve(
        program: LinearProgram,
        hessian: Map<Pair<Int, Int>, Rational>,
        timeoutMillis: Long?,
        started: TimeMark,
    ): FloatingPointOutcome {
        val highs = checkNotNull(api.create()) { "HiGHS could not create an instance" }
        try {
            configure(highs)
            check(api.setCallback(highs, callback, null) == 0) { "HiGHS rejected its interrupt callback" }
            for (type in listOf(SIMPLEX_INTERRUPT, IPM_INTERRUPT, MIP_INTERRUPT)) {
                check(api.startCallback(highs, type) == 0) { "HiGHS rejected interrupt callback $type" }
            }
            // QP interruption is available from HiGHS 1.16; older libraries reject this callback.
            api.startCallback(highs, QP_INTERRUPT)
            pass(highs, program)
            if (hessian.isNotEmpty()) pass(highs, program.columns.size, hessian)
            val remaining = timeoutMillis?.let { (it - started.elapsedNow().inWholeMilliseconds).coerceAtLeast(0) }
            if (remaining == 0L) return FloatingPointOutcome(FloatingPointStatus.TIME_LIMIT, null)
            remaining?.let { api.setDoubleOptionValue(highs, "time_limit", it / MILLIS_PER_SECOND) }
            api.run(highs)
            return outcome(highs, program.columns.size)
        } finally {
            api.destroy(highs)
        }
    }

    private fun configure(highs: Pointer) {
        api.setBoolOptionValue(highs, "output_flag", 0)
        api.setDoubleOptionValue(highs, "mip_rel_gap", 0.0)
        api.setDoubleOptionValue(highs, "mip_abs_gap", 0.0)
    }

    /** Passes [program] row-wise; strict rows never reach floating-point routes. */
    private fun pass(
        highs: Pointer,
        program: LinearProgram,
    ) {
        val infinity = api.getInfinity(highs)
        val columns = program.columns.size
        val rows = program.rows.size
        val nonZeros = program.rows.sumOf { it.terms.size }
        val cost = DoubleArray(columns.coerceAtLeast(1))
        val lower = DoubleArray(columns.coerceAtLeast(1))
        val upper = DoubleArray(columns.coerceAtLeast(1))
        val integrality = IntArray(columns.coerceAtLeast(1))
        program.columns.forEachIndexed { i, column ->
            cost[i] = 0.0
            lower[i] = column.lower?.let { approximate(it) } ?: -infinity
            upper[i] = column.upper?.let { approximate(it) } ?: infinity
            integrality[i] = if (column.integer) 1 else 0
        }
        program.objective?.terms?.forEach { (i, c) -> cost[i] = approximate(c) }
        val rowLower = DoubleArray(rows.coerceAtLeast(1))
        val rowUpper = DoubleArray(rows.coerceAtLeast(1))
        val starts = IntArray(rows.coerceAtLeast(1))
        val indices = IntArray(nonZeros.coerceAtLeast(1))
        val values = DoubleArray(nonZeros.coerceAtLeast(1))
        var next = 0
        program.rows.forEachIndexed { r, row ->
            check(row.relation != LinearRelation.LESS) { "Strict rows are rejected during support" }
            val rhs = approximate(row.rhs)
            rowLower[r] = if (row.relation == LinearRelation.EQUAL) rhs else -infinity
            rowUpper[r] = rhs
            starts[r] = next
            row.terms.forEach { (i, c) ->
                indices[next] = i
                values[next] = approximate(c)
                next++
            }
        }
        val goal = program.objective
        val status =
            api.passMip(
                highs,
                columns,
                rows,
                nonZeros,
                ROW_WISE,
                if (goal?.maximize == true) MAXIMIZE else MINIMIZE,
                goal?.let { approximate(it.constant) } ?: 0.0,
                cost,
                lower,
                upper,
                rowLower,
                rowUpper,
                starts,
                indices,
                values,
                integrality,
            )
        if (status == STATUS_ERROR) throw BackendExecutionException("HiGHS rejected the program")
    }

    /** Passes the upper triangle keyed `(i, j)`, `i ≤ j`, as HiGHS' lower triangle by columns: column `i` holds rows `j`. */
    private fun pass(
        highs: Pointer,
        dimension: Int,
        upper: Map<Pair<Int, Int>, Rational>,
    ) {
        val entries = upper.entries.sortedWith(compareBy({ it.key.first }, { it.key.second }))
        val starts = IntArray(dimension + 1)
        val indices = IntArray(entries.size)
        val values = DoubleArray(entries.size)
        var next = 0
        for (column in 0..dimension) {
            starts[column] = next
            while (next < entries.size && entries[next].key.first == column) {
                indices[next] = entries[next].key.second
                values[next] = approximate(entries[next].value)
                next++
            }
        }
        val status = api.passHessian(highs, dimension, entries.size, TRIANGULAR, starts, indices, values)
        if (status == STATUS_ERROR) throw BackendExecutionException("HiGHS rejected the Hessian")
    }

    private fun outcome(
        highs: Pointer,
        columns: Int,
    ): FloatingPointOutcome {
        val model = api.getModelStatus(highs)
        val primal = IntByReference()
        api.getIntInfoValue(highs, "primal_solution_status", primal)
        val values =
            if (primal.value == SOLUTION_FEASIBLE || model == HighsStatus.MODEL_EMPTY) {
                val buffer = DoubleArray(columns.coerceAtLeast(1))
                api.getSolution(highs, buffer, null, null, null)
                buffer.take(columns)
            } else {
                null
            }
        return FloatingPointOutcome(HighsStatus.of(model), values, "HiGHS model status $model")
    }

    private companion object {
        const val SIMPLEX_INTERRUPT = 1
        const val IPM_INTERRUPT = 2
        const val MIP_INTERRUPT = 6
        const val QP_INTERRUPT = 11
        const val MILLIS_PER_SECOND = 1000.0
        const val ROW_WISE = 2
        const val MINIMIZE = 1
        const val MAXIMIZE = -1
        const val STATUS_ERROR = -1
        const val SOLUTION_FEASIBLE = 2
        const val TRIANGULAR = 1
    }
}
