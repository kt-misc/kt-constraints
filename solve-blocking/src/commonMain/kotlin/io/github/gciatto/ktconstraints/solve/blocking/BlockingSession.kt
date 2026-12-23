package io.github.gciatto.ktconstraints.solve.blocking

import io.github.gciatto.ktconstraints.core.bool.BoolExpr
import io.github.gciatto.ktconstraints.core.domain.IntDomain
import io.github.gciatto.ktconstraints.core.integer.IntExpr
import io.github.gciatto.ktconstraints.core.integer.IntVar
import io.github.gciatto.ktconstraints.core.real.RealExpr
import io.github.gciatto.ktconstraints.model.Objective
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.incremental.CheckResult
import io.github.gciatto.ktconstraints.solve.incremental.Checkpoint
import io.github.gciatto.ktconstraints.solve.incremental.IncrementalSession
import io.github.gciatto.ktconstraints.solve.result.SolveResult
import org.gciatto.kt.math.BigInteger
import kotlin.jvm.JvmOverloads

/**
 * Blocking view of one [IncrementalSession], opened by [BlockingSolver.openSession]. Checks are satisfiability
 * queries and optimizations re-optimize the active assertions; on the JVM they are also available as futures that the owning solver cancels when closed.
 * Single consumer: do not overlap calls.
 */
expect class BlockingSession : AutoCloseable {
    /** Engine and execution route of the session. */
    val descriptor: SolverDescriptor

    /** Creates a fresh integer variable over [domain] and declares it in the current frame. */
    fun intVar(
        name: String,
        domain: IntDomain,
    ): IntVar

    /** Creates a fresh integer variable over the inclusive interval [min]..[max] and declares it. */
    fun intVar(
        name: String,
        min: Long,
        max: Long,
    ): IntVar

    /** Creates a fresh integer variable over the inclusive interval [min]..[max] and declares it. */
    fun intVar(
        name: String,
        min: Int,
        max: Int,
    ): IntVar

    /** Declares an integer variable over the inclusive interval [min]..[max] with arbitrary-precision bounds. */
    fun intVar(
        name: String,
        min: BigInteger,
        max: BigInteger,
    ): IntVar

    /** Minimizes [objective] on the calling thread, for this call only, like [optimize]. */
    @JvmOverloads
    fun minimize(
        objective: IntExpr,
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): SolveResult

    /** Minimizes [objective] on the calling thread, for this call only, like [optimize]. */
    @JvmOverloads
    fun minimize(
        objective: RealExpr,
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): SolveResult

    /** Maximizes [objective] on the calling thread, for this call only, like [optimize]. */
    @JvmOverloads
    fun maximize(
        objective: IntExpr,
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): SolveResult

    /** Maximizes [objective] on the calling thread, for this call only, like [optimize]. */
    @JvmOverloads
    fun maximize(
        objective: RealExpr,
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): SolveResult

    /** Asserts [constraint] in the current frame. */
    fun add(constraint: BoolExpr)

    /** Opens a frame and returns the checkpoint restoring the assertions present now. */
    fun push(): Checkpoint

    /** Restores [checkpoint], invalidating it and newer checkpoints. */
    fun popTo(checkpoint: Checkpoint)

    /** Checks on the calling thread the active assertions plus [assumptions], which hold for this check only. */
    @JvmOverloads
    fun check(
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): CheckResult

    /** Optimizes on the calling thread [objective] over the active assertions plus [assumptions], for this call only. */
    @JvmOverloads
    fun optimize(
        objective: Objective,
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): SolveResult

    /** Checks with batch execution options. */
    fun check(
        assumptions: List<BoolExpr>,
        options: SolveOptions,
    ): CheckResult

    /** Optimizes with batch execution options. */
    fun optimize(
        objective: Objective,
        assumptions: List<BoolExpr>,
        options: SolveOptions,
    ): SolveResult

    override fun close()
}
