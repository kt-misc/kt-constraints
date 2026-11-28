package io.github.gciatto.ktconstraints.solve.linear

import io.github.gciatto.ktconstraints.core.Rational

/**
 * Exact polynomial of degree at most two over column indices: `Σ quadratic[(i, j)]·x[i]·x[j] + linear`, with `i ≤ j`
 * and no zero coefficients. Coefficients are those of the monomials as written, not of a Hessian.
 */
internal data class Polynomial(
    val quadratic: Map<Pair<Int, Int>, Rational>,
    val linear: Affine,
) {
    /** Whether no monomial has degree two. */
    val isAffine: Boolean get() = quadratic.isEmpty()

    operator fun plus(other: Polynomial): Polynomial {
        val merged = quadratic.toMutableMap()
        other.quadratic.forEach { (pair, coefficient) -> merged[pair] = (merged[pair] ?: Rational.ZERO) + coefficient }
        return Polynomial(merged.filterValues { it != Rational.ZERO }, linear + other.linear)
    }

    operator fun minus(other: Polynomial): Polynomial = this + other * Rational.of(-1)

    operator fun times(factor: Rational): Polynomial =
        if (factor == Rational.ZERO) ZERO else Polynomial(quadratic.mapValues { it.value * factor }, linear * factor)

    /** The exact product, or null when it has degree above two. */
    operator fun times(other: Polynomial): Polynomial? =
        when {
            other.isConstant -> this * other.linear.constant
            isConstant -> other * linear.constant
            // shortcut: refuses degree-three intermediates even when they would cancel; expand fully if models need it.
            !isAffine || !other.isAffine -> null
            else -> {
                val products = mutableMapOf<Pair<Int, Int>, Rational>()
                linear.terms.forEach { (i, a) ->
                    other.linear.terms.forEach { (j, b) ->
                        val pair = if (i <= j) i to j else j to i
                        products[pair] = (products[pair] ?: Rational.ZERO) + a * b
                    }
                }
                Polynomial(products.filterValues { it != Rational.ZERO }, Affine.ZERO) +
                    of(other.linear * linear.constant) +
                    of(Affine(linear.terms) * other.linear.constant)
            }
        }

    private val isConstant: Boolean get() = isAffine && linear.terms.isEmpty()

    companion object {
        val ZERO = Polynomial(emptyMap(), Affine.ZERO)

        fun of(affine: Affine): Polynomial = Polynomial(emptyMap(), affine)
    }
}
