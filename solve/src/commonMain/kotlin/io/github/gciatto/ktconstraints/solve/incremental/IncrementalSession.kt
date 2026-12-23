package io.github.gciatto.ktconstraints.solve.incremental
import io.github.gciatto.ktconstraints.core.Variable
import io.github.gciatto.ktconstraints.core.VariableFactory
import io.github.gciatto.ktconstraints.core.bool.BoolExpr
import io.github.gciatto.ktconstraints.core.domain.IntDomain
import io.github.gciatto.ktconstraints.core.integer.IntExpr
import io.github.gciatto.ktconstraints.core.integer.IntVar
import io.github.gciatto.ktconstraints.core.real.RealExpr
import io.github.gciatto.ktconstraints.model.Objective
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.result.SolveResult
import org.gciatto.kt.math.BigInteger

/**
 * Single-consumer assertion store over a model's variables, with reversible frames and repeated checks.
 * Repeated checks are satisfiability queries, not domain propagation.
 */
interface IncrementalSession : AutoCloseable {
    /** Engine and route executing this session. */
    val descriptor: SolverDescriptor

    /**
     * Adds [variable], with its domain, to the current frame; popping that frame forgets both. Variables already in
     * the session and unsupported sorts are rejected. Declared variables join the projected output.
     */
    fun declare(variable: Variable)

    /** Creates a fresh integer variable over [domain] and [declare]s it in the current frame. */
    fun intVar(
        name: String,
        domain: IntDomain,
    ): IntVar = VariableFactory.empty().intVar(name, domain).also(::declare)

    /** Creates a fresh integer variable over the inclusive interval [min]..[max] and [declare]s it. */
    fun intVar(
        name: String,
        min: Long,
        max: Long,
    ): IntVar = intVar(name, IntDomain.of(min, max))

    /** Creates a fresh integer variable over the inclusive interval [min]..[max] and [declare]s it. */
    fun intVar(
        name: String,
        min: Int,
        max: Int,
    ): IntVar = intVar(name, IntDomain.of(min, max))

    /** Declares an integer variable over the inclusive interval [min]..[max] with arbitrary-precision bounds. */
    fun intVar(
        name: String,
        min: BigInteger,
        max: BigInteger,
    ): IntVar = intVar(name, IntDomain.of(min, max))

    /** Asserts [constraint] in the current frame; foreign variables and unsupported nodes change nothing. */
    fun add(constraint: BoolExpr)

    /** Opens a frame and returns the checkpoint restoring the assertions present now. */
    fun push(): Checkpoint

    /** Restores [checkpoint], invalidating it and newer checkpoints; stale or foreign checkpoints are rejected. */
    fun popTo(checkpoint: Checkpoint)

    /** Checks the active assertions plus [assumptions], which hold for this check only. */
    suspend fun check(
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): CheckResult = check(assumptions, SolveOptions(timeoutMillis = timeoutMillis))

    /**
     * Optimizes [objective] over the active assertions plus [assumptions]; both the objective and the assumptions hold
     * for this call only, so the session can be edited and optimized again. The result has the meaning of a batch
     * solve: `OPTIMAL` with the optimum, `FEASIBLE` with an incumbent and any proven bound when a limit stops the
     * search, `INFEASIBLE`, `UNBOUNDED` or `UNKNOWN`. Routes without
     * [io.github.gciatto.ktconstraints.solve.SolverCapability.INCREMENTAL_OPTIMIZATION] reject every call.
     */
    suspend fun optimize(
        objective: Objective,
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): SolveResult = optimize(objective, assumptions, SolveOptions(timeoutMillis = timeoutMillis))

    /** Checks with the same execution preferences and validation as batch solving. */
    suspend fun check(
        assumptions: List<BoolExpr> = emptyList(),
        options: SolveOptions,
    ): CheckResult {
        require(options == SolveOptions(timeoutMillis = options.timeoutMillis)) { "This session only supports timeout options" }
        return check(assumptions, options.timeoutMillis)
    }

    /** Optimizes with the same execution preferences, objectives and evidence as batch solving. */
    suspend fun optimize(
        objective: Objective,
        assumptions: List<BoolExpr> = emptyList(),
        options: SolveOptions,
    ): SolveResult {
        require(options == SolveOptions(timeoutMillis = options.timeoutMillis)) { "This session only supports timeout options" }
        return optimize(objective, assumptions, options.timeoutMillis)
    }

    /** Minimizes [objective] for this call only, like [optimize] with [Objective.Minimize]. */
    suspend fun minimize(
        objective: IntExpr,
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): SolveResult = optimize(Objective.Minimize(objective), assumptions, timeoutMillis)

    /** Minimizes [objective] for this call only, like [optimize] with [Objective.MinimizeReal]. */
    suspend fun minimize(
        objective: RealExpr,
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): SolveResult = optimize(Objective.MinimizeReal(objective), assumptions, timeoutMillis)

    /** Maximizes [objective] for this call only, like [optimize] with [Objective.Maximize]. */
    suspend fun maximize(
        objective: IntExpr,
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): SolveResult = optimize(Objective.Maximize(objective), assumptions, timeoutMillis)

    /** Maximizes [objective] for this call only, like [optimize] with [Objective.MaximizeReal]. */
    suspend fun maximize(
        objective: RealExpr,
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): SolveResult = optimize(Objective.MaximizeReal(objective), assumptions, timeoutMillis)

    /** Releases engine resources; idempotent. */
    override fun close()
}
