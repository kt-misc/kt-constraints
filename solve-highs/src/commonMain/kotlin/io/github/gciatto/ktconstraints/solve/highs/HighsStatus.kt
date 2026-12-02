@file:OptIn(io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi::class)

package io.github.gciatto.ktconstraints.solve.highs

import io.github.gciatto.ktconstraints.solve.linear.floating.FloatingPointStatus

/** Maps HiGHS model status codes to shared execution evidence. */
internal object HighsStatus {
    /** HiGHS' status for a model with no rows or columns. */
    const val MODEL_EMPTY = 6

    private const val MODEL_OPTIMAL = 7
    private const val MODEL_INFEASIBLE = 8
    private const val MODEL_UNBOUNDED_OR_INFEASIBLE = 9
    private const val MODEL_UNBOUNDED = 10
    private const val MODEL_TIME_LIMIT = 13
    private const val MODEL_INTERRUPT = 17
    private const val MODEL_HIGHS_INTERRUPT = 19

    /** Maps the status codes shared by the C and Wasm APIs, retaining unknown codes as [FloatingPointStatus.OTHER]. */
    fun of(model: Int): FloatingPointStatus =
        when (model) {
            MODEL_OPTIMAL, MODEL_EMPTY -> FloatingPointStatus.OPTIMAL
            MODEL_INFEASIBLE -> FloatingPointStatus.INFEASIBLE
            MODEL_UNBOUNDED_OR_INFEASIBLE -> FloatingPointStatus.INFEASIBLE_OR_UNBOUNDED
            MODEL_UNBOUNDED -> FloatingPointStatus.UNBOUNDED
            MODEL_TIME_LIMIT -> FloatingPointStatus.TIME_LIMIT
            MODEL_INTERRUPT, MODEL_HIGHS_INTERRUPT -> FloatingPointStatus.INTERRUPTED
            else -> FloatingPointStatus.OTHER
        }
}
