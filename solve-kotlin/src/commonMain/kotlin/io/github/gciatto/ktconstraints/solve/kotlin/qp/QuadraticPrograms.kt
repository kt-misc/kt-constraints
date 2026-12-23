package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.linear.FloatingPointPrograms
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.spi.exception.UnsupportedModelException
import io.github.gciatto.ktconstraints.solve.spi.support.SupportReport

/**
 * Which models the pure-Kotlin route optimizes with its exact quadratic programming solver: a quadratic objective over
 * linear relations, including integer columns. Linearizable products retain their existing route.
 */
internal object QuadraticPrograms {
    /** Rejection of strict inequalities, whose infimum may not be attained. */
    const val STRICT: String = "Strict real inequality under a quadratic objective"

    /** Translates once when [model] goes to the quadratic programming solver; otherwise retains its existing route. */
    fun translate(model: ConstraintModel): QuadraticProgram? {
        if (model.objective == null) return null
        val program =
            try {
                QuadraticProgram.of(model)
            } catch (_: UnsupportedModelException) {
                return null
            }
        return program.takeIf {
            it.objective?.hessian?.isNotEmpty() == true &&
                (it.objective?.real == true || it.isConvex)
        }
    }

    /** Why the solver cannot optimize the translated [program]. */
    fun report(program: QuadraticProgram): SupportReport =
        SupportReport(
            listOfNotNull(
                STRICT.takeIf { program.hasStrictRows },
                FloatingPointPrograms.NONCONVEX.takeUnless { program.isConvex },
            ),
        )
}
