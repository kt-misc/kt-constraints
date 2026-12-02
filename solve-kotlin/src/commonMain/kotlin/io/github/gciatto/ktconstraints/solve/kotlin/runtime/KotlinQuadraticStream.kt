package io.github.gciatto.ktconstraints.solve.kotlin.runtime

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.kotlin.lp.BranchAndBound
import io.github.gciatto.ktconstraints.solve.kotlin.lp.Relaxation
import io.github.gciatto.ktconstraints.solve.kotlin.lp.SimplexStopped
import io.github.gciatto.ktconstraints.solve.kotlin.qp.QpResult
import io.github.gciatto.ktconstraints.solve.kotlin.qp.QuadraticRelaxation
import io.github.gciatto.ktconstraints.solve.kotlin.qp.VerifiedQpSolver
import io.github.gciatto.ktconstraints.solve.linear.FloatingPointPrograms
import io.github.gciatto.ktconstraints.solve.linear.LinearSolution
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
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
 * Optimizes a convex continuous or mixed-integer quadratic program exactly. Every outcome carries evidence checked independently: KKT
 * multipliers for an optimum, a Farkas vector for infeasibility, a ray along the Hessian's kernel for unboundedness.
 * Without such evidence the result is unknown. Emits at most one incumbent.
 */
internal class KotlinQuadraticStream(
    /** Source model for validated assignment projection. */
    private val model: ConstraintModel,
    /** Search limits and result policy. */
    private val options: SolveOptions,
    descriptor: SolverDescriptor,
    onClosed: () -> Unit,
    /** Exact lowered objective and feasible region, shared with the support check. */
    private val program: QuadraticProgram,
    /** Continuous-QP execution entry point. */
    private val solver: (QuadraticProgram, () -> Boolean) -> QpResult = { program, stopped ->
        VerifiedQpSolver.solve(program, stopped = stopped)
    },
    /** Optional node relaxation for deterministic evidence tests. */
    relaxation: Relaxation? = null,
    /** Isolated mixed-integer search workers. */
    private val workers: Int = 1,
) : ManagedSolutionStream(descriptor, onClosed) {
    /** Original objective direction, converted from maximization scores. */
    private val sign = if (program.objective?.maximize == true) Rational.ONE else Rational.of(-1)

    /** Start of the stream's timeout budget. */
    private val started = TimeSource.Monotonic.markNow()

    /** Cooperative cancellation flag polled by node solvers. */
    @Volatile
    private var released = false

    /** The same integer search used by MILP, with certified QP nodes. */
    private val search = if (program.hasIntegers) BranchAndBound(relaxation ?: QuadraticRelaxation(program, ::stopped), ::stopped) else null

    /** Pending terminal event after the incumbent. */
    private var completion: SolveCompleted? = null

    /** Latest validated source assignment. */
    private var incumbent: SolutionFound? = null

    /** Emits one incumbent, then the completion evidence. */
    override suspend fun readNext(): SolutionEvent {
        completion?.let { pending ->
            val limited = incumbent != null && options.solutionLimit?.let { it <= 1 } == true
            return if (limited) finish(SolveStatus.FEASIBLE, TerminationReason.RESOURCE_LIMIT) else pending
        }
        if (search != null) return mixedInteger(search)
        if (options.timeoutMillis == 0L) return finish(SolveStatus.UNKNOWN, TerminationReason.TIMEOUT)
        return continuous()
    }

    /** Converts cooperative continuous interruption into an explicit terminal status. */
    private fun continuous(): SolutionEvent =
        try {
            when (val outcome = solver(program, ::stopped)) {
                is QpResult.Optimal -> {
                    val solution = LinearSolution(program.linear, outcome.x)
                    if (!solution.isFeasible) throw BackendExecutionException("${descriptor.id} produced a solution violating the program")
                    val found = FloatingPointPrograms.found(model, solution).also { incumbent = it }
                    finish(SolveStatus.OPTIMAL, TerminationReason.COMPLETED)
                    found
                }
                is QpResult.Infeasible -> finish(SolveStatus.INFEASIBLE, TerminationReason.COMPLETED)
                is QpResult.Unbounded -> finish(SolveStatus.UNBOUNDED, TerminationReason.COMPLETED)
                QpResult.Unknown -> finish(SolveStatus.UNKNOWN, TerminationReason.COMPLETED)
            }
        } catch (_: SimplexStopped) {
            finish(SolveStatus.UNKNOWN, interruptionReason())
        }

    /** Cancels continuous and mixed-integer search cooperatively. */
    override fun release() {
        released = true
    }

    /** Timeout and cancellation probe shared with the integer search and active-set iterations. */
    private fun stopped(): Boolean = released || options.timeoutMillis?.let { started.elapsedNow().inWholeMilliseconds >= it } == true

    /** Converts certified search outcomes and interrupted searches into stream evidence. */
    private suspend fun mixedInteger(search: BranchAndBound): SolutionEvent =
        try {
            when (val outcome = search.maximizeParallel(workers, { stop -> QuadraticRelaxation(program, stop) })) {
                BranchAndBound.Outcome.Infeasible -> finish(SolveStatus.INFEASIBLE, TerminationReason.COMPLETED)
                BranchAndBound.Outcome.Unbounded -> finish(SolveStatus.UNBOUNDED, TerminationReason.COMPLETED)
                is BranchAndBound.Outcome.Optimal -> {
                    val found = emit(outcome.incumbent.values)
                    finish(SolveStatus.OPTIMAL, TerminationReason.COMPLETED, outcome.incumbent.score.real * sign)
                    found
                }
            }
        } catch (_: SimplexStopped) {
            val reason = interruptionReason()
            val found = search.incumbent?.let { emit(it.values) }
            val complete =
                finish(if (found == null) SolveStatus.UNKNOWN else SolveStatus.FEASIBLE, reason, search.bestBound()?.real?.times(sign))
            found ?: complete
        }

    /** Shared interpretation of a cooperative stop without mathematical evidence. */
    private fun interruptionReason(): TerminationReason =
        when {
            released -> TerminationReason.CANCELLED
            stopped() -> TerminationReason.TIMEOUT
            else -> TerminationReason.RESOURCE_LIMIT
        }

    /** Validates every source column, including integer columns, before projection. */
    private fun emit(values: List<Rational>): SolutionFound {
        val solution = LinearSolution(program.linear, values)
        if (!solution.isFeasible) throw BackendExecutionException("${descriptor.id} produced a solution violating the program")
        return FloatingPointPrograms.found(model, solution).also { incumbent = it }
    }

    /** Records exactly the proof status established by this search. */
    private fun finish(
        status: SolveStatus,
        reason: TerminationReason,
        bound: Rational? = null,
    ): SolveCompleted {
        val real = program.objective?.real == true
        val value = incumbent?.realObjectiveValue
        val bestBound = bound ?: value?.takeIf { status == SolveStatus.OPTIMAL }
        val integerBound = bound?.let { if (sign == Rational.ONE) it.floor() else -(-it).floor() }
        val technique = if (search == null) "quadratic-programming" else "branch-and-bound"
        val result =
            SolveResult(
                status,
                incumbent?.assignment,
                descriptor,
                reason,
                metadata = SolveMetadata(statistics = mapOf("technique" to technique) + search?.statistics().orEmpty()),
                realObjectiveValue = value.takeIf { real },
                realBestBound = bestBound.takeIf { real },
                objectiveValue = incumbent?.objectiveValue.takeUnless { real },
                bestBound = (integerBound ?: incumbent?.objectiveValue?.takeIf { status == SolveStatus.OPTIMAL }).takeUnless { real },
            )
        return SolveCompleted(result).also { completion = it }
    }
}
