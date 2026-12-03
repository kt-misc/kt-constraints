package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.kotlin.math.GaussianElimination
import io.github.gciatto.ktconstraints.solve.kotlin.math.RationalMatrix
import io.github.gciatto.ktconstraints.solve.linear.LinearRow

/** Shared exact KKT equations for Newton steps and absolute primal/dual reconstruction. */
internal object QuadraticKkt {
    suspend fun solve(
        problem: QuadraticProblem,
        rows: List<LinearRow>,
        primal: List<Rational>,
        dual: List<Rational>,
        stopped: () -> Boolean = { false },
    ): List<Rational>? {
        val n = problem.size
        val size = n + rows.size
        val matrix =
            RationalMatrix.of(
                size,
                size,
                (0 until size).flatMap { i ->
                    List(size) { j ->
                        when {
                            i < n && j < n -> problem.q(i, j)
                            i < n -> rows[j - n].terms[i] ?: Rational.ZERO
                            j < n -> rows[i - n].terms[j] ?: Rational.ZERO
                            else -> Rational.ZERO
                        }
                    }
                },
            )
        return GaussianElimination.solve(matrix, primal + dual, stopped).particular
    }
}
