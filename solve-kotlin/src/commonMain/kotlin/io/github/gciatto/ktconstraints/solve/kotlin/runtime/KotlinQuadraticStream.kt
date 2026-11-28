package io.github.gciatto.ktconstraints.solve.kotlin.runtime

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.kotlin.qp.ActiveSetQpSolver
import io.github.gciatto.ktconstraints.solve.kotlin.qp.QpResult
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

/**
 * Optimizes a convex continuous quadratic program exactly. Every outcome carries evidence checked independently: KKT
 * multipliers for an optimum, a Farkas vector for infeasibility, a ray along the Hessian's kernel for unboundedness.
 * Without such evidence the result is unknown. Emits at most one incumbent.
 */
internal class KotlinQuadraticStream(
    private val model: ConstraintModel,
    private val options: SolveOptions,
    descriptor: SolverDescriptor,
    onClosed: () -> Unit,
    private val solver: (QuadraticProgram) -> QpResult = { ActiveSetQpSolver.solve(it) },
) : ManagedSolutionStream(descriptor, onClosed) {
    private val program = QuadraticProgram.of(model)
    private var completion: SolveCompleted? = null
    private var incumbent: SolutionFound? = null

    override suspend fun readNext(): SolutionEvent {
        completion?.let { pending ->
            val limited = incumbent != null && options.solutionLimit?.let { it <= 1 } == true
            return if (limited) finish(SolveStatus.FEASIBLE, TerminationReason.RESOURCE_LIMIT) else pending
        }
        if (options.timeoutMillis == 0L) return finish(SolveStatus.UNKNOWN, TerminationReason.TIMEOUT)
        // shortcut: the exact solver does not poll for timeouts or cancellation; add stop checks with the active-set solver.
        return when (val outcome = solver(program)) {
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
    }

    override fun release() = Unit

    private fun finish(
        status: SolveStatus,
        reason: TerminationReason,
    ): SolveCompleted {
        val value = incumbent?.realObjectiveValue
        val result =
            SolveResult(
                status,
                incumbent?.assignment,
                descriptor,
                reason,
                metadata = SolveMetadata(statistics = mapOf("technique" to "quadratic-programming")),
                realObjectiveValue = value,
                realBestBound = value?.takeIf { status == SolveStatus.OPTIMAL },
            )
        return SolveCompleted(result).also { completion = it }
    }
}
