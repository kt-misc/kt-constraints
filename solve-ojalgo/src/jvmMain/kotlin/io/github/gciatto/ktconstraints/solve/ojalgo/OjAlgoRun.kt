@file:OptIn(io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi::class)

package io.github.gciatto.ktconstraints.solve.ojalgo

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.linear.LinearProgram
import io.github.gciatto.ktconstraints.solve.linear.LinearRelation
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.linear.approximate
import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointOutcome
import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointRun
import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointStatus
import kotlinx.coroutines.future.await
import org.ojalgo.optimisation.ExpressionsBasedModel
import org.ojalgo.optimisation.Optimisation
import org.ojalgo.optimisation.integer.IntegerStrategy
import org.ojalgo.type.context.NumberContext
import java.util.concurrent.CompletableFuture
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** One worker-owned model; interruption also cancels ojAlgo's branch-and-bound worker futures. */
internal class OjAlgoRun : FloatingPointRun {
    private val lock = Any()
    private var interrupted = false
    private var worker: Thread? = null

    override suspend fun run(
        program: QuadraticProgram,
        timeoutMillis: Long?,
    ): FloatingPointOutcome =
        synchronized(lock) {
            val started = TimeSource.Monotonic.markNow()
            if (interrupted) {
                CompletableFuture.completedFuture(FloatingPointOutcome(FloatingPointStatus.INTERRUPTED, null, "Cancelled before execution"))
            } else {
                CompletableFuture.supplyAsync(
                    { solve(program.linear, program.objective?.hessian.orEmpty(), timeoutMillis, started) },
                ) { task ->
                    worker =
                        Thread(task, "kt-constraints-ojalgo").apply {
                            isDaemon = true
                            start()
                        }
                }
            }
        }.await()

    override fun interrupt() {
        synchronized(lock) {
            interrupted = true
            worker?.interrupt()
        }
    }

    private fun solve(
        program: LinearProgram,
        hessian: Map<Pair<Int, Int>, Rational>,
        timeoutMillis: Long?,
        started: TimeMark,
    ): FloatingPointOutcome {
        val native = ExpressionsBasedModel()
        try {
            native.options.integer(IntegerStrategy.newConfigurable().withGapTolerance(NumberContext.of(PRECISION, PRECISION)))
            populate(native, program, hessian)
            val remaining = timeoutMillis?.let { (it - started.elapsedNow().inWholeMilliseconds).coerceAtLeast(0) }
            if (remaining == 0L) return FloatingPointOutcome(FloatingPointStatus.TIME_LIMIT, null)
            native.options.time_abort = remaining ?: Long.MAX_VALUE
            native.options.time_suffice = remaining ?: Long.MAX_VALUE
            val result = if (program.objective?.maximize == true) native.maximise() else native.minimise()
            val status = status(result.state, timeoutMillis, started)
            val values = if (result.state.isFeasible) List(program.columns.size) { result.doubleValue(it) } else null
            return FloatingPointOutcome(status, values, "ojAlgo state ${result.state}")
        } finally {
            native.dispose()
        }
    }

    private fun status(
        state: Optimisation.State,
        timeoutMillis: Long?,
        started: TimeMark,
    ): FloatingPointStatus =
        when (state) {
            Optimisation.State.OPTIMAL, Optimisation.State.DISTINCT -> FloatingPointStatus.OPTIMAL
            Optimisation.State.INFEASIBLE -> FloatingPointStatus.INFEASIBLE
            Optimisation.State.UNBOUNDED -> FloatingPointStatus.UNBOUNDED
            else ->
                when {
                    Thread.currentThread().isInterrupted -> FloatingPointStatus.INTERRUPTED
                    timeoutMillis != null && started.elapsedNow().inWholeMilliseconds >= timeoutMillis ->
                        FloatingPointStatus.TIME_LIMIT
                    else -> FloatingPointStatus.OTHER
                }
        }

    private fun populate(
        native: ExpressionsBasedModel,
        program: LinearProgram,
        hessian: Map<Pair<Int, Int>, Rational>,
    ) {
        program.columns.forEachIndexed { index, column ->
            native.newVariable("v$index").apply {
                integer(column.integer)
                column.lower?.let { lower(approximate(it)) }
                column.upper?.let { upper(approximate(it)) }
                // ojAlgo 57.7.0 otherwise fixes unused, unset columns to zero, overwriting their bounds.
                setValue(0)
            }
        }
        program.rows.forEachIndexed { index, row ->
            val expression = native.newExpression("r$index")
            row.terms.forEach { (i, coefficient) -> expression.set(i, approximate(coefficient)) }
            check(row.relation != LinearRelation.LESS) { "Strict rows are rejected during support" }
            if (row.relation == LinearRelation.EQUAL) expression.level(approximate(row.rhs)) else expression.upper(approximate(row.rhs))
        }
        val objective = native.newExpression("objective").weight(1)
        program.objective?.terms?.forEach { (i, coefficient) -> objective.set(i, approximate(coefficient)) }
        hessian.forEach { (indices, coefficient) ->
            val (i, j) = indices
            // ½·xᵀQx has diagonal Qii/2 and cross-term Qij (the symmetric entry supplies the other half).
            objective.set(i, j, approximate(coefficient) / if (i == j) 2.0 else 1.0)
        }
    }

    private companion object {
        const val PRECISION = 16
    }
}
