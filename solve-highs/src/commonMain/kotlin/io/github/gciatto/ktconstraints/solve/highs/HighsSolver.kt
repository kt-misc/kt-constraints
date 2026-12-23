@file:OptIn(io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi::class)

package io.github.gciatto.ktconstraints.solve.highs

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.linear.FloatingPointPrograms
import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointRun
import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointStream
import io.github.gciatto.ktconstraints.solve.spi.managed.ManagedConstraintSolver
import io.github.gciatto.ktconstraints.solve.spi.managed.ManagedSolutionStream
import kotlin.time.TimeSource

/** Solves linear and convex continuous quadratic programs with HiGHS, one fresh [FloatingPointRun] per solve. */
internal class HighsSolver(
    override val descriptor: SolverDescriptor,
    private val runs: () -> FloatingPointRun,
) : ManagedConstraintSolver() {
    override fun openStream(
        model: ConstraintModel,
        options: SolveOptions,
        onClosed: () -> Unit,
    ): ManagedSolutionStream {
        val started = TimeSource.Monotonic.markNow()
        return FloatingPointStream(
            model,
            { FloatingPointPrograms.lowerQuadratic(model, options) },
            options,
            descriptor,
            runs(),
            started = started,
            onClosed = onClosed,
        )
    }
}
