package io.github.gciatto.ktconstraints.solve.kotlin.runtime

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.kotlin.lp.BranchAndBound
import io.github.gciatto.ktconstraints.solve.kotlin.lp.LinearRelaxation
import io.github.gciatto.ktconstraints.solve.kotlin.lp.SimplexStopped
import io.github.gciatto.ktconstraints.solve.linear.LinearProgram
import io.github.gciatto.ktconstraints.solve.result.SolveMetadata
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.spi.managed.ManagedSolutionStream
import io.github.gciatto.ktconstraints.solve.stream.SolutionEvent
import io.github.gciatto.ktconstraints.solve.stream.SolveCompleted
import kotlin.concurrent.Volatile
import kotlin.time.TimeSource

/**
 * Optimizes a linear or mixed-integer program's objective, real or integer, with exact branch and bound over the
 * simplex: an exact optimum, an unattained supremum or infimum reported as a bound with a feasible incumbent,
 * unboundedness or infeasibility. Emits at most one incumbent; a stop keeps the best integral solution found so far, with the proven
 * bound of the unexplored nodes.
 */
internal class KotlinLinearStream(
    model: ConstraintModel,
    private val options: SolveOptions,
    descriptor: SolverDescriptor,
    onClosed: () -> Unit,
    private val workers: Int = 1,
) : ManagedSolutionStream(descriptor, onClosed) {
    private val program = LinearProgram.of(model)
    private val goal = requireNotNull(program.objective)
    private val sign = if (goal.maximize) Rational.ONE else Rational.of(-1)
    private val started = TimeSource.Monotonic.markNow()
    private val results = ProgramStreamResults(model, program, descriptor)
    private var provenBound: Rational? = null
    private val search = BranchAndBound(program, stopped = { released || expired() })

    @Volatile
    private var released = false

    override suspend fun readNext(): SolutionEvent {
        results.replay(options) { finish(SolveStatus.FEASIBLE, TerminationReason.RESOURCE_LIMIT) }?.let { return it }
        return try {
            solve()
        } catch (_: SimplexStopped) {
            val reason = if (released) TerminationReason.CANCELLED else TerminationReason.TIMEOUT
            // The real part bounds the score: a remaining δ term only marks a bound approached through strict rows.
            val bound = search.bestBound()?.let { goal.constant + it.real * sign }
            val best = search.incumbent ?: return finish(SolveStatus.UNKNOWN, reason, bound)
            results.emit(best.values)
            finish(SolveStatus.FEASIBLE, reason, bound)
        }
    }

    override fun release() {
        released = true
    }

    private suspend fun solve(): SolutionEvent {
        if (expired()) throw SimplexStopped()
        return when (
            val outcome =
                search.maximizeParallel(
                    workers,
                    { stop -> LinearRelaxation(program, stop) },
                    goal.terms.mapValues { it.value * sign },
                )
        ) {
            BranchAndBound.Outcome.Infeasible -> finish(SolveStatus.INFEASIBLE, TerminationReason.COMPLETED)
            BranchAndBound.Outcome.Unbounded -> finish(SolveStatus.UNBOUNDED, TerminationReason.COMPLETED)
            is BranchAndBound.Outcome.Optimal -> {
                val found = results.emit(outcome.incumbent.values)
                val optimum = outcome.incumbent.score
                // A remaining δ term means the optimum is approached through strict rows but never reached.
                val attained = optimum.delta == Rational.ZERO
                val bound = optimum.real * sign + goal.constant
                finish(if (attained) SolveStatus.OPTIMAL else SolveStatus.FEASIBLE, TerminationReason.COMPLETED, bound)
                found
            }
        }
    }

    private fun metadata(): SolveMetadata = SolveMetadata(statistics = mapOf("technique" to "branch-and-bound") + search.statistics())

    private fun expired(): Boolean = options.timeoutMillis?.let { started.elapsedNow().inWholeMilliseconds >= it } == true

    private fun finish(
        status: SolveStatus,
        reason: TerminationReason,
        bound: Rational? = provenBound,
    ): SolveCompleted {
        provenBound = bound
        val found = results.incumbent
        val consistent =
            if (goal.real) {
                bound?.takeIf { status != SolveStatus.OPTIMAL || it == found?.realObjectiveValue }
            } else {
                val integral = results.integerBound(bound)
                bound?.takeIf { status != SolveStatus.OPTIMAL || integral == found?.objectiveValue }
            }
        return results.finish(status, reason, consistent, metadata())
    }
}
