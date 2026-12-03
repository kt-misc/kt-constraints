package io.github.gciatto.ktconstraints.solve.spi.algebra

import io.github.gciatto.ktconstraints.core.Rational

/** Exact shape of a quadratic function over the whole space, from the definiteness of its Hessian. */
enum class Convexity {
    /** Zero Hessian: the function is affine. */
    LINEAR,

    /** Positive definite Hessian. */
    STRICTLY_CONVEX,

    /** Positive semidefinite, singular, nonzero Hessian. */
    CONVEX,

    /** Negative definite Hessian. */
    STRICTLY_CONCAVE,

    /** Negative semidefinite, singular, nonzero Hessian. */
    CONCAVE,

    /** Hessian with both positive and negative curvature. */
    INDEFINITE,
    ;

    /** Exact classification. */
    companion object {
        /**
         * The shape of a function of [size] variables with the upper-triangular Hessian [upper], keyed by `(i, j)` with
         * `i ≤ j < size`; variables absent from [upper] make it singular. Symmetric
         * elimination with diagonal pivots is a congruence, so pivot signs give the inertia exactly; when only zero
         * diagonals remain, a nonzero coupling is a `[[0, a], [a, 0]]` minor and makes the form indefinite.
         */
        fun of(
            upper: Map<Pair<Int, Int>, Rational>,
            size: Int,
        ): Convexity {
            if (upper.all { (pair, value) -> pair.first == pair.second || value == Rational.ZERO }) {
                return shape(upper.values.count { it > Rational.ZERO }, upper.values.count { it < Rational.ZERO }, size)
            }
            val indices = upper.keys.flatMap { listOf(it.first, it.second) }.distinct()
            val position = indices.withIndex().associate { (k, i) -> i to k }
            val matrix = Array(indices.size) { Array(indices.size) { Rational.ZERO } }
            upper.forEach { (pair, q) ->
                val i = position.getValue(pair.first)
                val j = position.getValue(pair.second)
                matrix[i][j] = q
                matrix[j][i] = q
            }
            val remaining = indices.indices.toMutableList()
            var positive = 0
            var negative = 0
            while (remaining.isNotEmpty()) {
                val k = remaining.firstOrNull { matrix[it][it] != Rational.ZERO }
                if (k == null) {
                    return if (remaining.any { i ->
                            remaining.any { j -> matrix[i][j] != Rational.ZERO }
                        }
                    ) {
                        INDEFINITE
                    } else {
                        shape(positive, negative, size)
                    }
                }
                val pivot = matrix[k][k]
                if (pivot > Rational.ZERO) positive++ else negative++
                remaining -= k
                for (i in remaining) {
                    val factor = matrix[i][k] / pivot
                    if (factor != Rational.ZERO) for (j in remaining) matrix[i][j] = matrix[i][j] - factor * matrix[k][j]
                }
            }
            return shape(positive, negative, size)
        }

        private fun shape(
            positive: Int,
            negative: Int,
            size: Int,
        ): Convexity =
            when {
                positive > 0 && negative > 0 -> INDEFINITE
                positive == size && size > 0 -> STRICTLY_CONVEX
                positive > 0 -> CONVEX
                negative == size && size > 0 -> STRICTLY_CONCAVE
                negative > 0 -> CONCAVE
                else -> LINEAR
            }
    }
}
