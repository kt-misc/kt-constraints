package io.github.gciatto.ktconstraints.solve.linear.floating

import io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi

/** Execution evidence distinguished by floating-point adapters; OTHER carries no proof. */
@ExperimentalKtConstraintsApi
enum class FloatingPointStatus {
    /** The engine reports an optimum. */
    OPTIMAL,

    /** The engine reports no feasible point. */
    INFEASIBLE,

    /** The engine reports an improving unbounded direction. */
    UNBOUNDED,

    /** The engine cannot distinguish infeasibility from unboundedness. */
    INFEASIBLE_OR_UNBOUNDED,

    /** The time limit stopped execution; an incumbent may exist. */
    TIME_LIMIT,

    /** Execution was interrupted; an incumbent may exist. */
    INTERRUPTED,

    /** No proof was reported; an incumbent still requires validation. */
    OTHER,
}
