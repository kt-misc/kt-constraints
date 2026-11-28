package io.github.gciatto.ktconstraints.solve.spi.feature

/** Shape of a model's objective. */
enum class ObjectiveKind {
    /** Satisfaction. */
    NONE,

    /** A linear integer or real expression. */
    LINEAR,

    /** An integer or real polynomial of degree two, once products are expanded and like terms collected. */
    QUADRATIC,

    /** An expression that is no polynomial of degree at most two. */
    NONLINEAR,
}
