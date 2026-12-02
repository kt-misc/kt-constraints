package io.github.gciatto.ktconstraints.solve.linear.floating

import io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi

/** Evidence and optional incumbent from one floating-point invocation; SPI shared by adapters. */
@ExperimentalKtConstraintsApi
class FloatingPointOutcome(
    /** Execution evidence, independent of incumbent availability. */
    val status: FloatingPointStatus,
    /** One value per column, or null when no incumbent is available. */
    val values: List<Double>?,
    /** Engine diagnostics. */
    val detail: String = "",
)
