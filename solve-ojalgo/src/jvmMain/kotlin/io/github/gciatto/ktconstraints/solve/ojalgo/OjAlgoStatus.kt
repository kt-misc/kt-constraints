package io.github.gciatto.ktconstraints.solve.ojalgo

/** The execution evidence distinguished by the adapter. */
internal enum class OjAlgoStatus {
    OPTIMAL,
    INFEASIBLE,
    UNBOUNDED,
    TIME_LIMIT,
    INTERRUPTED,
    OTHER,
}
