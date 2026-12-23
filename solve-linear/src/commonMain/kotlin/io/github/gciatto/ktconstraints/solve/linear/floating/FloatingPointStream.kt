package io.github.gciatto.ktconstraints.solve.linear.floating

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.linear.FloatingPointPrograms
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.result.SolveMetadata
import io.github.gciatto.ktconstraints.solve.result.SolveResult
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.spi.managed.ManagedSolutionStream
import io.github.gciatto.ktconstraints.solve.stream.SolutionEvent
import io.github.gciatto.ktconstraints.solve.stream.SolutionFound
import io.github.gciatto.ktconstraints.solve.stream.SolveCompleted
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** One floating-point run, emitting at most one exactly checked incumbent and then its completion. */
@io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi
class FloatingPointStream(
    private val model: ConstraintModel,
    translate: () -> QuadraticProgram,
    private val options: SolveOptions,
    descriptor: SolverDescriptor,
    private val run: FloatingPointRun,
    private val started: TimeMark = TimeSource.Monotonic.markNow(),
    onClosed: () -> Unit,
) : ManagedSolutionStream(descriptor, onClosed) {
    private val program = translate()
    private var completion: SolveCompleted? = null
    private var incumbent: SolutionFound? = null
    private val messages = mutableListOf<String>()

    override suspend fun readNext(): SolutionEvent {
        completion?.let { pending ->
            // A solution limit stops the stream at its incumbent: optimality is not claimed beyond the limit.
            val limited = incumbent != null && options.solutionLimit?.let { it <= 1 } == true
            return if (limited) finish(SolveStatus.FEASIBLE, incumbent, TerminationReason.RESOURCE_LIMIT) else pending
        }
        val remaining = remainingMillis()
        if (remaining == 0L) return finish(SolveStatus.UNKNOWN, null, TerminationReason.TIMEOUT)
        val outcome = run.run(program, remaining)
        if (outcome.detail.isNotEmpty()) messages += outcome.detail
        return when (outcome.status) {
            FloatingPointStatus.OPTIMAL -> incumbent(outcome, SolveStatus.OPTIMAL, TerminationReason.COMPLETED)
            FloatingPointStatus.INFEASIBLE -> finish(SolveStatus.INFEASIBLE, null, TerminationReason.COMPLETED)
            FloatingPointStatus.UNBOUNDED -> finish(SolveStatus.UNBOUNDED, null, TerminationReason.COMPLETED)
            FloatingPointStatus.INFEASIBLE_OR_UNBOUNDED -> finish(SolveStatus.INFEASIBLE_OR_UNBOUNDED, null, TerminationReason.COMPLETED)
            FloatingPointStatus.TIME_LIMIT -> incumbent(outcome, SolveStatus.FEASIBLE, TerminationReason.TIMEOUT)
            FloatingPointStatus.INTERRUPTED -> incumbent(outcome, SolveStatus.FEASIBLE, TerminationReason.CANCELLED)
            FloatingPointStatus.OTHER -> incumbent(outcome, SolveStatus.FEASIBLE, TerminationReason.SOLVER_FAILURE)
        }
    }

    private fun remainingMillis(): Long? = options.timeoutMillis?.let { (it - started.elapsedNow().inWholeMilliseconds).coerceAtLeast(0) }

    override fun release() = run.interrupt()

    /** Emits the checked incumbent of [outcome], if any, with [status]; without one, completes as unknown. */
    private fun incumbent(
        outcome: FloatingPointOutcome,
        status: SolveStatus,
        reason: TerminationReason,
    ): SolutionEvent {
        val values = outcome.values ?: return finish(SolveStatus.UNKNOWN, null, reason)
        val solution = FloatingPointPrograms.accept(program.linear, values, options, descriptor.id)
        messages += "Floating-point solution: largest exact excess ${solution.violation}"
        val found = FloatingPointPrograms.found(model, solution)
        // An engine calls a solved satisfaction model optimal; without an objective it is only a feasible solution.
        finish(if (model.objective == null && status == SolveStatus.OPTIMAL) SolveStatus.FEASIBLE else status, found, reason)
        incumbent = found
        return found
    }

    private fun finish(
        status: SolveStatus,
        found: SolutionFound?,
        reason: TerminationReason,
    ): SolveCompleted {
        val optimal = status == SolveStatus.OPTIMAL
        return SolveCompleted(
            SolveResult(
                status,
                found?.assignment,
                descriptor,
                reason,
                found?.objectiveValue,
                found?.objectiveValue?.takeIf { optimal },
                SolveMetadata(messages.toList()),
                found?.realObjectiveValue,
                found?.realObjectiveValue?.takeIf { optimal },
            ),
        ).also { completion = it }
    }
}
