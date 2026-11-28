package io.github.gciatto.ktconstraints.solve.linear

import io.github.gciatto.ktconstraints.core.Rational

/**
 * A quadratic objective `½·xᵀQx + Σ terms[i]·x[i] + constant` over column indices. [hessian] holds the upper triangle
 * of the symmetric `Q`, keyed by `(i, j)` with `i ≤ j`: a monomial `a·x[i]²` contributes `2a` at `(i, i)`, and
 * `a·x[i]·x[j]` contributes `a` at `(i, j)`.
 */
data class QuadraticObjective(
    /** Non-zero upper-triangular Hessian entries. */
    val hessian: Map<Pair<Int, Int>, Rational>,
    /** Non-zero linear coefficients by column index. */
    val terms: Map<Int, Rational>,
    /** Constant offset. */
    val constant: Rational,
    /** Whether larger values are better. */
    val maximize: Boolean,
    /** Whether the model's objective is real, rather than integer. */
    val real: Boolean,
) {
    /** The exact objective value at [values], indexed by column. */
    fun evaluate(values: List<Rational>): Rational {
        val half = Rational.of(1, 2)
        val quadratic =
            hessian.entries.fold(Rational.ZERO) { total, (pair, q) ->
                val (i, j) = pair
                total + (if (i == j) q * half else q) * values[i] * values[j]
            }
        return terms.entries.fold(quadratic + constant) { total, (i, c) -> total + c * values[i] }
    }

    internal companion object {
        fun of(
            polynomial: Polynomial,
            maximize: Boolean,
            real: Boolean,
        ): QuadraticObjective =
            QuadraticObjective(
                polynomial.quadratic.mapValues { (pair, a) -> if (pair.first == pair.second) a * Rational.of(2) else a },
                polynomial.linear.terms,
                polynomial.linear.constant,
                maximize,
                real,
            )
    }
}
