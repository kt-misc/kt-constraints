package io.github.gciatto.ktconstraints.solve.kotlin.runtime

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.linear.FloatingPointPrograms
import io.github.gciatto.ktconstraints.solve.linear.LinearProgram
import io.github.gciatto.ktconstraints.solve.linear.LinearSolution
import io.github.gciatto.ktconstraints.solve.result.SolveMetadata
import io.github.gciatto.ktconstraints.solve.result.SolveResult
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.spi.exception.BackendExecutionException
import io.github.gciatto.ktconstraints.solve.stream.SolutionFound
import io.github.gciatto.ktconstraints.solve.stream.SolveCompleted
import org.gciatto.kt.math.BigInteger

/** Exact incumbent validation, projection and result fields shared by linear and quadratic streams. */
internal class ProgramStreamResults(
    private val model: ConstraintModel,
    private val program: LinearProgram,
    private val descriptor: SolverDescriptor,
) {
    var incumbent: SolutionFound? = null
        private set
    private var completion: SolveCompleted? = null

    /** Replays completion, letting the stream retain its bound policy when a solution limit intervenes. */
    fun replay(
        options: SolveOptions,
        limited: () -> SolveCompleted,
    ): SolveCompleted? =
        completion?.let { pending ->
            if (incumbent != null && options.solutionLimit?.let { it <= 1 } == true) limited() else pending
        }

    /** Validates every source column before output projection. */
    fun emit(values: List<Rational>): SolutionFound {
        val solution = LinearSolution(program, values)
        if (!solution.isFeasible) throw BackendExecutionException("${descriptor.id} produced a solution violating the program")
        return FloatingPointPrograms.found(model, solution).also { incumbent = it }
    }

    /** An integer objective bound rounds towards possible integer values. */
    fun integerBound(bound: Rational?): BigInteger? = bound?.let { if (program.objective?.maximize == true) it.floor() else -(-it).floor() }

    /** Records the stream's evidence with integer bounds rounded towards possible integer objective values. */
    fun finish(
        status: SolveStatus,
        reason: TerminationReason,
        bound: Rational?,
        metadata: SolveMetadata,
    ): SolveCompleted {
        val goal = program.objective
        val real = goal?.real == true
        val integerBound = if (real) null else integerBound(bound)
        return SolveCompleted(
            SolveResult(
                status,
                incumbent?.assignment,
                descriptor,
                reason,
                metadata = metadata,
                realObjectiveValue = incumbent?.realObjectiveValue.takeIf { real },
                realBestBound = bound.takeIf { real },
                objectiveValue = incumbent?.objectiveValue.takeUnless { real },
                bestBound = integerBound.takeUnless { real },
            ),
        ).also { completion = it }
    }
}
