@file:OptIn(io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi::class)

package io.github.gciatto.ktconstraints.solve.ojalgo

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.linear.FloatingPointPrograms
import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointStream
import io.github.gciatto.ktconstraints.solve.spi.managed.ManagedConstraintSolver
import io.github.gciatto.ktconstraints.solve.spi.managed.ManagedSolutionStream
import kotlin.time.TimeSource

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
        val started = TimeSource.Monotonic.markNow()
        return FloatingPointStream(
            model,
            { FloatingPointPrograms.lowerQuadratic(model, options, mixedInteger = true) },
            options,
            descriptor,
            runs(),
            started = started,
            onClosed = onClosed,
        )
    }
}
