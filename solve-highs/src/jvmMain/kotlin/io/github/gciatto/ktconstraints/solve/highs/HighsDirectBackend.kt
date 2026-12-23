@file:OptIn(io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi::class)

package io.github.gciatto.ktconstraints.solve.highs

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.ConstraintSolver
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.linear.FloatingPointPrograms
import io.github.gciatto.ktconstraints.solve.spi.BackendAvailability
import io.github.gciatto.ktconstraints.solve.spi.SolverBackend
import io.github.gciatto.ktconstraints.solve.spi.exception.BackendUnavailableException
import io.github.gciatto.ktconstraints.solve.spi.support.SupportReport

/**
 * JVM HiGHS C API route through JNA. Loads `KT_CONSTRAINTS_HIGHS_LIBRARY` when set, otherwise the HiGHS bundled
 * in OR-Tools' runtime jar. One library is loaded per process. Real models require `SolveOptions.numericTolerance`.
 */
class HighsDirectBackend(
    private val libraryPath: String = JvmHighsLibrary.defaultPath,
) : SolverBackend {
    override val descriptor: SolverDescriptor = HighsRoutes.DIRECT

    override fun availability(): BackendAvailability =
        JvmHighsLibrary.load(libraryPath)?.let { BackendAvailability(false, it) } ?: BackendAvailability(true)

    override fun support(
        model: ConstraintModel,
        options: SolveOptions,
    ): SupportReport = FloatingPointPrograms.reportQuadratic(model, options)

    override fun createSolver(): ConstraintSolver {
        val probe = availability()
        if (!probe.available) throw BackendUnavailableException("${descriptor.id}: ${probe.reason}")
        return HighsSolver(descriptor) { JvmHighsRun(JvmHighsLibrary.api) }
    }
}
