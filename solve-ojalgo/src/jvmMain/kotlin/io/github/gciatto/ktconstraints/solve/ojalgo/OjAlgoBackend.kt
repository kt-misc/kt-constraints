@file:OptIn(io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi::class)

package io.github.gciatto.ktconstraints.solve.ojalgo

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.ConstraintSolver
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.linear.FloatingPointPrograms
import io.github.gciatto.ktconstraints.solve.spi.BackendAvailability
import io.github.gciatto.ktconstraints.solve.spi.SolverBackend
import io.github.gciatto.ktconstraints.solve.spi.support.SupportReport

/**
 * JVM-only ojAlgo route for LP, MILP and convex quadratic optimization. Models with reals require explicit
 * [SolveOptions.numericTolerance]; all returned incumbents are checked exactly within that tolerance.
 */
class OjAlgoBackend : SolverBackend {
    override val descriptor: SolverDescriptor = OjAlgoRoutes.DIRECT

    override fun availability(): BackendAvailability = BackendAvailability(true)

    override fun support(
        model: ConstraintModel,
        options: SolveOptions,
    ): SupportReport = FloatingPointPrograms.reportQuadratic(model, options, mixedInteger = true)

    override fun createSolver(): ConstraintSolver = OjAlgoSolver(descriptor) { OjAlgoRun() }
}
