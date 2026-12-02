package io.github.gciatto.ktconstraints.solve.kotlin.runtime

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.kotlin.lp.BranchAndBound
import io.github.gciatto.ktconstraints.solve.kotlin.lp.LinearRelaxation
import io.github.gciatto.ktconstraints.solve.kotlin.lp.SimplexStopped
import io.github.gciatto.ktconstraints.solve.linear.FloatingPointPrograms
import io.github.gciatto.ktconstraints.solve.linear.LinearProgram
import io.github.gciatto.ktconstraints.solve.linear.LinearSolution
import io.github.gciatto.ktconstraints.solve.result.SolveMetadata
import io.github.gciatto.ktconstraints.solve.result.SolveResult
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.spi.exception.BackendExecutionException
import io.github.gciatto.ktconstraints.solve.spi.managed.ManagedSolutionStream
import io.github.gciatto.ktconstraints.solve.stream.SolutionEvent
import io.github.gciatto.ktconstraints.solve.stream.SolutionFound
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
    private val model: ConstraintModel,
    private val options: SolveOptions,
    descriptor: SolverDescriptor,
    onClosed: () -> Unit,
    private val workers: Int = 1,
) : ManagedSolutionStream(descriptor, onClosed) {
    private val program = LinearProgram.of(model)
    private val goal = requireNotNull(program.objective)
    private val sign = if (goal.maximize) Rational.ONE else Rational.of(-1)
    private val started = TimeSource.Monotonic.markNow()
    private var completion: SolveCompleted? = null
    private var provenBound: Rational? = null
    private var incumbent: SolutionFound? = null
    private val search = BranchAndBound(program, stopped = { released || expired() })

    @Volatile
    private var released = false

    override suspend fun readNext(): SolutionEvent {
        completion?.let { pending ->
            val limited = incumbent != null && options.solutionLimit?.let { it <= 1 } == true
            return if (limited) finish(SolveStatus.FEASIBLE, TerminationReason.RESOURCE_LIMIT) else pending
        }
        return try {
            solve()
        } catch (_: SimplexStopped) {
            val reason = if (released) TerminationReason.CANCELLED else TerminationReason.TIMEOUT
            // The real part bounds the score: a remaining δ term only marks a bound approached through strict rows.
            val bound = search.bestBound()?.let { goal.constant + it.real * sign }
            val best = search.incumbent ?: return finish(SolveStatus.UNKNOWN, reason, bound)
            emit(best.values)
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
                val found = emit(outcome.incumbent.values)
                val optimum = outcome.incumbent.score
                // A remaining δ term means the optimum is approached through strict rows but never reached.
                val attained = optimum.delta == Rational.ZERO
                val bound = optimum.real * sign + goal.constant
                finish(if (attained) SolveStatus.OPTIMAL else SolveStatus.FEASIBLE, TerminationReason.COMPLETED, bound)
                found
            }
        }
    }

    /** Checks exact [values] against the program and records them as the incumbent. */
    private fun emit(values: List<Rational>): SolutionFound {
        val solution = LinearSolution(program, values)
        if (!solution.isFeasible) throw BackendExecutionException("${descriptor.id} produced a solution violating the program")
        return FloatingPointPrograms.found(model, solution).also { incumbent = it }
    }

    private fun metadata(): SolveMetadata = SolveMetadata(statistics = mapOf("technique" to "branch-and-bound") + search.statistics())

    private fun expired(): Boolean = options.timeoutMillis?.let { started.elapsedNow().inWholeMilliseconds >= it } == true

    private fun finish(
        status: SolveStatus,
        reason: TerminationReason,
        bound: Rational? = provenBound,
    ): SolveCompleted {
        provenBound = bound
        val found = incumbent
        val result =
            if (goal.real) {
                SolveResult(
                    status,
                    found?.assignment,
                    descriptor,
                    reason,
                    metadata = metadata(),
                    realObjectiveValue = found?.realObjectiveValue,
                    realBestBound = bound?.takeIf { status != SolveStatus.OPTIMAL || it == found?.realObjectiveValue },
                )
            } else {
                // An integer objective takes integer values only, so its bound rounds towards the incumbent.
                val integral = bound?.let { if (goal.maximize) it.floor() else -(-it).floor() }
                SolveResult(
                    status,
                    found?.assignment,
                    descriptor,
                    reason,
                    objectiveValue = found?.objectiveValue,
                    bestBound = integral?.takeIf { status != SolveStatus.OPTIMAL || it == found?.objectiveValue },
                    metadata = metadata(),
                )
            }
        return SolveCompleted(result).also { completion = it }
    }
}
