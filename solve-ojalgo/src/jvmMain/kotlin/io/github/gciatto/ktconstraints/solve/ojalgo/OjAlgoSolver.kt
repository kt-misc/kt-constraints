@file:OptIn(io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi::class)

package io.github.gciatto.ktconstraints.solve.ojalgo

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointStream
import io.github.gciatto.ktconstraints.solve.spi.exception.UnsupportedModelException
import io.github.gciatto.ktconstraints.solve.spi.managed.ManagedConstraintSolver
import io.github.gciatto.ktconstraints.solve.spi.managed.ManagedSolutionStream

/** Solves linear and convex quadratic programs with ojAlgo, one fresh [OjAlgoRun] per solve. */
internal class OjAlgoSolver(
    override val descriptor: SolverDescriptor,
    private val runs: () -> OjAlgoRun,
) : ManagedConstraintSolver() {
    override fun openStream(
        model: ConstraintModel,
        options: SolveOptions,
        onClosed: () -> Unit,
    ): ManagedSolutionStream {
        val report = OjAlgoBackend().support(model, options)
        if (!report.isSupported) throw UnsupportedModelException(report)
        val program = QuadraticProgram.of(model)
        return FloatingPointStream(model, program, options, descriptor, runs(), onClosed)
    }
}
