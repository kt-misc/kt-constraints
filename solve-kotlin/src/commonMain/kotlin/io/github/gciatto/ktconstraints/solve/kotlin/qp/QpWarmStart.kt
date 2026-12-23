package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.linear.LinearRow

/** Untrusted primal point and working rows; rows are matched by value across changing node bounds. */
internal data class QpWarmStart(
    val point: List<Rational> = emptyList(),
    val active: List<LinearRow> = emptyList(),
)
