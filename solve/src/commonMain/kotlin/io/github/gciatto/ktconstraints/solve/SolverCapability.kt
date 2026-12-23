package io.github.gciatto.ktconstraints.solve

/** Runtime capabilities must be checked independently from platform availability. */
enum class SolverCapability {
    SATISFACTION,
    OPTIMIZATION,
    ENUMERATION,
    INCREMENTAL_ASSERTIONS,
    BACKTRACKING,
    DOMAIN_PROPAGATION,
    ENTAILMENT,
    ASSUMPTIONS,
    INTEGER_ARITHMETIC,
    REAL_ARITHMETIC,
    BITVECTORS,
    GLOBAL_CONSTRAINTS,
    UNSAT_CORES,

    /**
     * Real arithmetic in floating point, within tolerances rather than exactly. Such routes take real models only when
     * the caller sets [SolveOptions.numericTolerance]; their solutions are re-checked exactly against it.
     */
    FLOATING_POINT_REALS,

    /**
     * Optimizing a real objective that is neither linear nor a quadratic program's objective, such as a cubic one or a
     * quadratic one under non-linear constraints. No bundled route offers it; models that need it are rejected before
     * any route runs, naming this requirement.
     */
    NONLINEAR_REAL_OBJECTIVES,

    /** Minimizing a convex, or maximizing a concave, quadratic objective over linear relations on reals. */
    CONVEX_QP,

    /** As [CONVEX_QP], with integer variables too. */
    CONVEX_MIQP,

    /** Optimizing any quadratic objective over linear relations on reals, to global optimality. */
    NONCONVEX_QP,

    /** As [NONCONVEX_QP], with integer variables too. */
    NONCONVEX_MIQP,

    /** Optimizing an objective over an incremental session's active assertions, call after call. */
    INCREMENTAL_OPTIMIZATION,
}
