package io.github.gciatto.ktconstraints.solve.linear.floating

import io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram

/** One platform run; SPI shared by adapters. */
@ExperimentalKtConstraintsApi
interface FloatingPointRun {
    /** Solves [program] to a zero MIP gap within [timeoutMillis] (null: no limit). */
    suspend fun run(
        program: QuadraticProgram,
        timeoutMillis: Long?,
    ): FloatingPointOutcome

    /** Requests interruption; may be called from another thread during [run]. */
    fun interrupt()
}
