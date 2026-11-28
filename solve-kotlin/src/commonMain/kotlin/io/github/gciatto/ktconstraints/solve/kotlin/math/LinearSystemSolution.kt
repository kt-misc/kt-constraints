package io.github.gciatto.ktconstraints.solve.kotlin.math

import io.github.gciatto.ktconstraints.core.Rational

/** Exact solution evidence; rank and kernel refer to the coefficient matrix even when inconsistent. */
internal class LinearSystemSolution(
    /** Any particular solution, or null exactly when the system is inconsistent. */
    val particular: List<Rational>?,
    val rank: Int,
    /** Independent kernel vectors in the original column order. */
    val nullSpace: List<List<Rational>>,
)
