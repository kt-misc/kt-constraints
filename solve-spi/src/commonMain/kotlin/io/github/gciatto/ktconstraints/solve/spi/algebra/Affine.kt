package io.github.gciatto.ktconstraints.solve.spi.algebra

import io.github.gciatto.ktconstraints.core.Rational

/** Exact affine form `Σ terms[i]·x[i] + constant` over column indices, without zero coefficients. */
data class Affine(
    /** Non-zero coefficients by column index. */
    val terms: Map<Int, Rational> = emptyMap(),
    /** Constant offset. */
    val constant: Rational = Rational.ZERO,
) {
    /** Exact sum. */
    operator fun plus(other: Affine): Affine {
        val merged = terms.toMutableMap()
        other.terms.forEach { (index, coefficient) -> merged[index] = (merged[index] ?: Rational.ZERO) + coefficient }
        return Affine(merged.filterValues { it != Rational.ZERO }, constant + other.constant)
    }

    /** Exact difference. */
    operator fun minus(other: Affine): Affine = this + other * Rational.of(-1)

    /** Exact scaling. */
    operator fun times(factor: Rational): Affine =
        if (factor == Rational.ZERO) ZERO else Affine(terms.mapValues { it.value * factor }, constant * factor)

    /** Factories. */
    companion object {
        /** The zero form. */
        val ZERO = Affine()

        /** The single column [index]. */
        fun of(index: Int): Affine = Affine(mapOf(index to Rational.ONE))

        /** The constant [constant]. */
        fun of(constant: Rational): Affine = Affine(constant = constant)
    }
}
