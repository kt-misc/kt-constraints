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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.future.future
import kotlinx.coroutines.runBlocking
import org.gciatto.kt.math.BigInteger
import java.util.concurrent.CompletableFuture

/**
 * Blocking view of one [IncrementalSession], opened by [BlockingSolver.openSession]. Checks are satisfiability
 * queries, either blocking or as futures that the owning solver cancels when closed. Single consumer: do not overlap
 * calls.
 */
@Suppress("TooManyFunctions") // One method per session operation, plus blocking and asynchronous variants.
actual class BlockingSession internal constructor(
    private val session: IncrementalSession,
    private val scope: CoroutineScope,
) : AutoCloseable {
    actual val descriptor: SolverDescriptor get() = session.descriptor

    actual fun intVar(
        name: String,
        domain: IntDomain,
    ): IntVar = session.intVar(name, domain)

    actual fun intVar(
        name: String,
        min: Long,
        max: Long,
    ): IntVar = session.intVar(name, min, max)

    actual fun intVar(
        name: String,
        min: Int,
        max: Int,
    ): IntVar = session.intVar(name, min, max)

    actual fun intVar(
        name: String,
        min: BigInteger,
        max: BigInteger,
    ): IntVar = session.intVar(name, min, max)

    @JvmOverloads
    actual fun minimize(
        objective: IntExpr,
        assumptions: List<BoolExpr>,
        timeoutMillis: Long?,
    ): SolveResult = runBlocking { session.minimize(objective, assumptions, timeoutMillis) }

    @JvmOverloads
    actual fun minimize(
        objective: RealExpr,
        assumptions: List<BoolExpr>,
        timeoutMillis: Long?,
    ): SolveResult = runBlocking { session.minimize(objective, assumptions, timeoutMillis) }

    @JvmOverloads
    actual fun maximize(
        objective: IntExpr,
        assumptions: List<BoolExpr>,
        timeoutMillis: Long?,
    ): SolveResult = runBlocking { session.maximize(objective, assumptions, timeoutMillis) }

    @JvmOverloads
    actual fun maximize(
        objective: RealExpr,
        assumptions: List<BoolExpr>,
        timeoutMillis: Long?,
    ): SolveResult = runBlocking { session.maximize(objective, assumptions, timeoutMillis) }

    actual fun add(constraint: BoolExpr) = session.add(constraint)

    actual fun push(): Checkpoint = session.push()

    actual fun popTo(checkpoint: Checkpoint) = session.popTo(checkpoint)

    @JvmOverloads
    actual fun check(
        assumptions: List<BoolExpr>,
        timeoutMillis: Long?,
    ): CheckResult = runBlocking { session.check(assumptions, timeoutMillis) }

    /** Checks in the background; cancelling the returned future cancels the check. */
    @JvmOverloads
    fun checkAsync(
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): CompletableFuture<CheckResult> = scope.future { session.check(assumptions, timeoutMillis) }

    @JvmOverloads
    actual fun optimize(
        objective: Objective,
        assumptions: List<BoolExpr>,
        timeoutMillis: Long?,
    ): SolveResult = runBlocking { session.optimize(objective, assumptions, timeoutMillis) }

    /** Optimizes in the background; cancelling the returned future cancels the optimization. */
    @JvmOverloads
    fun optimizeAsync(
        objective: Objective,
        assumptions: List<BoolExpr> = emptyList(),
        timeoutMillis: Long? = null,
    ): CompletableFuture<SolveResult> = scope.future { session.optimize(objective, assumptions, timeoutMillis) }

    /** Checks with batch execution options. */
    actual fun check(
        assumptions: List<BoolExpr>,
        options: SolveOptions,
    ): CheckResult = runBlocking { session.check(assumptions, options) }

    /** Checks asynchronously with batch execution options. */
    fun checkAsync(
        assumptions: List<BoolExpr>,
        options: SolveOptions,
    ): CompletableFuture<CheckResult> = scope.future { session.check(assumptions, options) }

    /** Optimizes with batch execution options. */
    actual fun optimize(
        objective: Objective,
        assumptions: List<BoolExpr>,
        options: SolveOptions,
    ): SolveResult = runBlocking { session.optimize(objective, assumptions, options) }

    /** Optimizes asynchronously with batch execution options. */
    fun optimizeAsync(
        objective: Objective,
        assumptions: List<BoolExpr>,
        options: SolveOptions,
    ): CompletableFuture<SolveResult> = scope.future { session.optimize(objective, assumptions, options) }

    actual override fun close() = session.close()
}
