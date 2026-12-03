@file:OptIn(ExperimentalWasmJsInterop::class)

package io.github.gciatto.ktconstraints.js.incremental
import io.github.gciatto.ktconstraints.core.domain.IntDomain
import io.github.gciatto.ktconstraints.js.expression.BoolExpression
import io.github.gciatto.ktconstraints.js.expression.IntExpression
import io.github.gciatto.ktconstraints.js.expression.RealExpression
import io.github.gciatto.ktconstraints.js.platform.AbortSignal
import io.github.gciatto.ktconstraints.js.platform.cancellable
import io.github.gciatto.ktconstraints.js.platform.toBigInteger
import io.github.gciatto.ktconstraints.js.solve.Outcome
import io.github.gciatto.ktconstraints.model.Objective
import io.github.gciatto.ktconstraints.solve.NumericTolerance
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.incremental.IncrementalSession
import io.github.gciatto.ktconstraints.solve.minizinc.MiniZincOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsBigInt
import kotlin.js.Promise

/**
 * Incremental assertion store over a model's variables with reversible frames. Repeated checks are satisfiability
 * queries, not propagation; optimizations re-optimize the active assertions. One check or optimization at a time.
 */
@Suppress("TooManyFunctions") // One method per session operation; JavaScript cannot overload real objectives.
@JsExport
class Session internal constructor(
    private val session: IncrementalSession,
) {
    private val scope = CoroutineScope(SupervisorJob())

    /** Declares a fresh integer variable over the inclusive interval [min]..[max] in the current frame. */
    fun intVar(
        name: String,
        min: JsBigInt,
        max: JsBigInt,
    ): IntExpression = IntExpression(session.intVar(name, IntDomain.of(min.toBigInteger(), max.toBigInteger())))

    /** Asserts [constraint] in the current frame. */
    fun add(constraint: BoolExpression) = session.add(constraint.expr)

    /** Opens a frame; the checkpoint restores the assertions present now. */
    fun push(): Checkpoint = Checkpoint(session.push())

    /** Restores [checkpoint]; stale or foreign checkpoints are rejected. */
    fun popTo(checkpoint: Checkpoint) = session.popTo(checkpoint.checkpoint)

    /** Checks the active assertions plus [assumptions], which hold for this check only; [signal] cancels it. */
    fun check(
        assumptions: Array<BoolExpression> = emptyArray(),
        timeoutMillis: Int? = null,
        signal: AbortSignal? = null,
    ): Promise<CheckOutcome> =
        scope.cancellable(signal) {
            CheckOutcome(session.check(assumptions.map { it.expr }, timeoutMillis?.toLong()), assumptions)
        }

    /** Minimizes [objective] over the active assertions plus [assumptions], both for this call only; [signal] cancels it. */
    fun minimize(
        objective: IntExpression,
        assumptions: Array<BoolExpression> = emptyArray(),
        timeoutMillis: Int? = null,
        signal: AbortSignal? = null,
    ): Promise<Outcome> = optimize(Objective.Minimize(objective.expr), assumptions, timeoutMillis, signal)

    /** Maximizes [objective] over the active assertions plus [assumptions], both for this call only; [signal] cancels it. */
    fun maximize(
        objective: IntExpression,
        assumptions: Array<BoolExpression> = emptyArray(),
        timeoutMillis: Int? = null,
        signal: AbortSignal? = null,
    ): Promise<Outcome> = optimize(Objective.Maximize(objective.expr), assumptions, timeoutMillis, signal)

    /** Minimizes the real [objective] exactly; see [minimize]. */
    fun minimizeReal(
        objective: RealExpression,
        assumptions: Array<BoolExpression> = emptyArray(),
        timeoutMillis: Int? = null,
        signal: AbortSignal? = null,
    ): Promise<Outcome> = optimize(Objective.MinimizeReal(objective.expr), assumptions, timeoutMillis, signal)

    /** Maximizes the real [objective] exactly; see [maximize]. */
    fun maximizeReal(
        objective: RealExpression,
        assumptions: Array<BoolExpression> = emptyArray(),
        timeoutMillis: Int? = null,
        signal: AbortSignal? = null,
    ): Promise<Outcome> = optimize(Objective.MaximizeReal(objective.expr), assumptions, timeoutMillis, signal)

    /** Checks with a batch options object: timeoutMillis, solutionLimit and numericTolerance. */
    fun checkWithOptions(
        assumptions: Array<BoolExpression> = emptyArray(),
        options: dynamic,
        signal: AbortSignal? = null,
    ): Promise<CheckOutcome> =
        scope.cancellable(signal) {
            CheckOutcome(session.check(assumptions.map { it.expr }, solveOptions(options)), assumptions)
        }

    /** Optimizes [objective] with a batch options object, for this call only. */
    fun minimizeWithOptions(
        objective: IntExpression,
        assumptions: Array<BoolExpression> = emptyArray(),
        options: dynamic,
        signal: AbortSignal? = null,
    ): Promise<Outcome> =
        scope.cancellable(signal) {
            Outcome(session.optimize(Objective.Minimize(objective.expr), assumptions.map { it.expr }, solveOptions(options)))
        }

    /** Optimizes [objective] with a batch options object, for this call only. */
    fun maximizeWithOptions(
        objective: IntExpression,
        assumptions: Array<BoolExpression> = emptyArray(),
        options: dynamic,
        signal: AbortSignal? = null,
    ): Promise<Outcome> =
        scope.cancellable(signal) {
            Outcome(session.optimize(Objective.Maximize(objective.expr), assumptions.map { it.expr }, solveOptions(options)))
        }

    /** Optimizes [objective] with a batch options object, for this call only. */
    fun minimizeRealWithOptions(
        objective: RealExpression,
        assumptions: Array<BoolExpression> = emptyArray(),
        options: dynamic,
        signal: AbortSignal? = null,
    ): Promise<Outcome> =
        scope.cancellable(signal) {
            Outcome(session.optimize(Objective.MinimizeReal(objective.expr), assumptions.map { it.expr }, solveOptions(options)))
        }

    /** Optimizes [objective] with a batch options object, for this call only. */
    fun maximizeRealWithOptions(
        objective: RealExpression,
        assumptions: Array<BoolExpression> = emptyArray(),
        options: dynamic,
        signal: AbortSignal? = null,
    ): Promise<Outcome> =
        scope.cancellable(signal) {
            Outcome(session.optimize(Objective.MaximizeReal(objective.expr), assumptions.map { it.expr }, solveOptions(options)))
        }

    private fun optimize(
        objective: Objective,
        assumptions: Array<BoolExpression>,
        timeoutMillis: Int?,
        signal: AbortSignal?,
    ): Promise<Outcome> =
        scope.cancellable(signal) { Outcome(session.optimize(objective, assumptions.map { it.expr }, timeoutMillis?.toLong())) }

    private fun solveOptions(options: dynamic): SolveOptions {
        fun integer(value: dynamic): Int? {
            if (value == null) return null
            require(jsTypeOf(value) == "number" && (value as Double).isFinite() && value == (value as Double).toInt()) {
                "Expected a finite integer option"
            }
            return (value as Double).toInt()
        }

        fun number(
            value: dynamic,
            default: Double,
        ): Double {
            if (value == null) return default
            require(jsTypeOf(value) == "number") { "Expected a numeric tolerance" }
            return value as Double
        }
        val tolerance = options?.numericTolerance
        val defaults = NumericTolerance()
        val tuning = options?.backendOptions
        val backendOptions =
            if (tuning == null) {
                emptyList()
            } else {
                require(js("Array.isArray(tuning)") as Boolean) { "Expected backendOptions to be an array" }
                (tuning as Array<dynamic>).map { option ->
                    require(option.type == "minizinc") { "Unknown backend options type" }
                    MiniZincOptions(integer(option.randomSeed)?.toLong(), integer(option.threads), option.freeSearch as? Boolean ?: false)
                }
            }
        return SolveOptions(
            timeoutMillis = integer(options?.timeoutMillis)?.toLong(),
            solutionLimit = integer(options?.solutionLimit),
            backendOptions = backendOptions,
            numericTolerance =
                if (tolerance == null) {
                    null
                } else {
                    NumericTolerance(
                        feasibility = number(tolerance.feasibility, defaults.feasibility),
                        integrality = number(tolerance.integrality, defaults.integrality),
                    )
                },
        )
    }

    /** Cancels a pending check and releases the session; idempotent. */
    fun close() {
        scope.cancel()
        session.close()
    }
}
