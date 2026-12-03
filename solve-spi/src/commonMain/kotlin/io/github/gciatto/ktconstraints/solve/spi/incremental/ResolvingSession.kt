package io.github.gciatto.ktconstraints.solve.spi.incremental

import io.github.gciatto.ktconstraints.core.Variable
import io.github.gciatto.ktconstraints.core.bool.BoolExpr
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.model.Objective
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.incremental.CheckResult
import io.github.gciatto.ktconstraints.solve.incremental.CheckStatus
import io.github.gciatto.ktconstraints.solve.incremental.Checkpoint
import io.github.gciatto.ktconstraints.solve.incremental.IncrementalSession
import io.github.gciatto.ktconstraints.solve.result.SolveResult
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.spi.managed.CheckpointStack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/** Owned assertion frames answered by solving immutable snapshots; no backend search state is retained. */
@OptIn(ExperimentalAtomicApi::class)
class ResolvingSession(
    private val model: ConstraintModel,
    override val descriptor: SolverDescriptor,
    private val validate: (ConstraintModel) -> Unit,
    private val solve: suspend (ConstraintModel, SolveOptions) -> SolveResult,
    private val onClosed: () -> Unit = {},
    private val checkSnapshot: (suspend (ConstraintModel, SolveOptions) -> CheckResult)? = null,
) : IncrementalSession {
    private val closed = AtomicBoolean(false)
    private val busy = AtomicBoolean(false)
    private val running = AtomicReference<Job?>(null)
    private val checkpoints = CheckpointStack()
    private val frames = mutableListOf(mutableListOf<BoolExpr>())
    private val declarations = mutableListOf(mutableListOf<Variable>())

    override fun declare(variable: Variable) =
        exclusive {
            require(variable !in model.variables && variable !in declarations.flatten()) { "Variable already in the session" }
            validate(SessionModels.of(model, declarations.flatten() + variable, frames.flatten(), null))
            declarations.last() += variable
        }

    override fun add(constraint: BoolExpr) =
        exclusive {
            validate(snapshot(listOf(constraint), null))
            frames.last() += constraint
        }

    override fun push(): Checkpoint =
        exclusive {
            frames.add(mutableListOf())
            declarations.add(mutableListOf())
            checkpoints.push()
        }

    override fun popTo(checkpoint: Checkpoint) =
        exclusive {
            repeat(checkpoints.popTo(checkpoint)) {
                frames.removeAt(frames.lastIndex)
                declarations.removeAt(declarations.lastIndex)
            }
        }

    override suspend fun check(
        assumptions: List<BoolExpr>,
        options: SolveOptions,
    ): CheckResult =
        exclusive {
            searching(CheckResult(CheckStatus.UNKNOWN, null, descriptor, TerminationReason.CANCELLED)) {
                val temporary = assumptions.toList()
                val snapshot = snapshot(temporary, null)
                val result = checkSnapshot?.invoke(snapshot, options) ?: asCheckResult(solve(snapshot, options))
                CheckResult(
                    result.status,
                    result.assignment,
                    result.descriptor,
                    result.terminationReason,
                    result.unsatCore?.filter { it in temporary },
                    result.metadata,
                )
            }
        }

    override suspend fun optimize(
        objective: Objective,
        assumptions: List<BoolExpr>,
        options: SolveOptions,
    ): SolveResult =
        exclusive {
            searching(SolveResult(SolveStatus.UNKNOWN, null, descriptor, TerminationReason.CANCELLED)) {
                solve(snapshot(assumptions.toList(), objective), options)
            }
        }

    private fun snapshot(
        assumptions: List<BoolExpr>,
        objective: Objective?,
    ): ConstraintModel = SessionModels.of(model, declarations.flatten(), frames.flatten() + assumptions, objective)

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            running.load()?.cancel()
            onClosed()
        }
    }

    /** Runs [action] as a child that [close] cancels; the caller then gets [cancelled] unless it was cancelled itself. */
    private suspend fun <R> searching(
        cancelled: R,
        action: suspend () -> R,
    ): R =
        coroutineScope {
            val call = async { action() }
            running.store(call)
            try {
                if (closed.load()) call.cancel()
                try {
                    call.await()
                } catch (stopped: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    if (!closed.load()) throw stopped
                    cancelled
                }
            } finally {
                running.compareAndSet(call, null)
            }
        }

    private inline fun <R> exclusive(action: () -> R): R {
        check(!closed.load()) { "Session is closed" }
        check(busy.compareAndSet(false, true)) { "Only one consumer may use a session" }
        try {
            check(!closed.load()) { "Session is closed" }
            return action()
        } finally {
            busy.store(false)
        }
    }
}
