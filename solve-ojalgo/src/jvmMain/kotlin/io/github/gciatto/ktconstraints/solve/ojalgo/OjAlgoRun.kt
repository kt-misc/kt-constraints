package io.github.gciatto.ktconstraints.solve.ojalgo

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.linear.LinearProgram
import io.github.gciatto.ktconstraints.solve.linear.LinearRelation
import io.github.gciatto.ktconstraints.solve.linear.approximate
import org.ojalgo.optimisation.ExpressionsBasedModel
import org.ojalgo.optimisation.Optimisation
import org.ojalgo.optimisation.integer.IntegerStrategy
import org.ojalgo.type.context.NumberContext
import java.util.concurrent.CompletableFuture
import kotlin.time.TimeSource

/** One worker-owned model; interruption also cancels ojAlgo's branch-and-bound worker futures. */
internal class OjAlgoRun {
    private val lock = Any()
    private var interrupted = false
    private var worker: Thread? = null

    fun run(
        program: LinearProgram,
        hessian: Map<Pair<Int, Int>, Rational>,
        timeoutMillis: Long?,
    ): CompletableFuture<OjAlgoOutcome> =
        synchronized(lock) {
            if (interrupted) {
                CompletableFuture.completedFuture(OjAlgoOutcome(OjAlgoStatus.INTERRUPTED, null, "Cancelled before execution"))
            } else {
                CompletableFuture.supplyAsync({ solve(program, hessian, timeoutMillis) }) { task ->
                    worker =
                        Thread(task, "kt-constraints-ojalgo").apply {
                            isDaemon = true
                            start()
                        }
                }
            }
        }

    fun interrupt() {
        synchronized(lock) {
            interrupted = true
            worker?.interrupt()
        }
    }

    private fun solve(
        program: LinearProgram,
        hessian: Map<Pair<Int, Int>, Rational>,
        timeoutMillis: Long?,
    ): OjAlgoOutcome {
        val started = TimeSource.Monotonic.markNow()
        val native = ExpressionsBasedModel()
        try {
            native.options.time_abort = timeoutMillis ?: Long.MAX_VALUE
            native.options.time_suffice = timeoutMillis ?: Long.MAX_VALUE
            native.options.integer(IntegerStrategy.newConfigurable().withGapTolerance(NumberContext.of(PRECISION, PRECISION)))
            populate(native, program, hessian)
            val result = if (program.objective?.maximize == true) native.maximise() else native.minimise()
            val status =
                when (result.state) {
                    Optimisation.State.OPTIMAL, Optimisation.State.DISTINCT -> OjAlgoStatus.OPTIMAL
                    Optimisation.State.INFEASIBLE -> OjAlgoStatus.INFEASIBLE
                    Optimisation.State.UNBOUNDED -> OjAlgoStatus.UNBOUNDED
                    else ->
                        when {
                            Thread.currentThread().isInterrupted -> OjAlgoStatus.INTERRUPTED
                            timeoutMillis != null && started.elapsedNow().inWholeMilliseconds >= timeoutMillis -> OjAlgoStatus.TIME_LIMIT
                            else -> OjAlgoStatus.OTHER
                        }
                }
            val values = if (result.state.isFeasible) List(program.columns.size) { result.doubleValue(it) } else null
            return OjAlgoOutcome(status, values, "ojAlgo state ${result.state}")
        } finally {
            native.dispose()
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
