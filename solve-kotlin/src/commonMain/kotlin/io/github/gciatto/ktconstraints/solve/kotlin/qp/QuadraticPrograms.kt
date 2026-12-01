package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.linear.LinearProgram
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.spi.support.SupportReport

/**
 * Which models the pure-Kotlin route optimizes with its exact quadratic programming solver: a quadratic objective over
 * linear relations, including integer columns. Linearizable products retain their existing route.
 */
internal object QuadraticPrograms {
    /** Rejection of strict inequalities, whose infimum may not be attained. */
    const val STRICT: String = "Strict real inequality under a quadratic objective"

    /** Rejection of an objective whose optimization is not a convex problem. */
    const val NONCONVEX: String = "Non-convex quadratic objective"

    /** Whether [model] goes to the quadratic programming solver. */
    fun handles(model: ConstraintModel): Boolean {
        if (model.objective == null || !QuadraticProgram.report(model).isSupported) return false
        val program = QuadraticProgram.of(model)
        return program.objective?.hessian?.isNotEmpty() == true &&
            !LinearProgram.report(model).isSupported &&
            (program.objective?.real == true || program.isConvex)
    }

    /** Why the solver cannot optimize [model], which it [handles]. */
    fun report(model: ConstraintModel): SupportReport {
        val program = QuadraticProgram.of(model)
        return SupportReport(listOfNotNull(STRICT.takeIf { program.hasStrictRows }, NONCONVEX.takeUnless { program.isConvex }))
    }
}
