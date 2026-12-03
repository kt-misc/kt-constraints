package io.github.gciatto.ktconstraints.solve.kotlin.math

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.kotlin.lp.SearchCheckpoint

/** Exact row reduction with nonzero row pivots; supports rectangular and singular systems. */
internal object GaussianElimination {
    suspend fun solve(
        matrix: RationalMatrix,
        rhs: List<Rational>,
        stopped: () -> Boolean = { false },
    ): LinearSystemSolution {
        val checkpoint = SearchCheckpoint(stopped)
        require(rhs.size == matrix.rows) { "Matrix and right hand side dimensions differ" }
        val rows =
            MutableList(matrix.rows) { i ->
                (List(matrix.columns) { j -> matrix[i, j] } + rhs[i]).toMutableList()
            }
        val pivots = mutableListOf<Int>()
        for (column in 0 until matrix.columns) {
            checkpoint.poll()
            val pivotRow = (pivots.size until matrix.rows).firstOrNull { rows[it][column] != Rational.ZERO } ?: continue
            val rank = pivots.size
            val swap = rows[rank]
            rows[rank] = rows[pivotRow]
            rows[pivotRow] = swap
            val pivot = rows[rank][column]
            for (j in column..matrix.columns) rows[rank][j] = rows[rank][j] / pivot
            for (i in 0 until matrix.rows) {
                if (i == rank) continue
                val factor = rows[i][column]
                if (factor == Rational.ZERO) continue
                for (j in column..matrix.columns) rows[i][j] = rows[i][j] - factor * rows[rank][j]
            }
            pivots += column
        }
        val particular =
            if ((pivots.size until matrix.rows).any { rows[it][matrix.columns] != Rational.ZERO }) {
                null
            } else {
                List(matrix.columns) { j -> pivots.indexOf(j).let { if (it < 0) Rational.ZERO else rows[it][matrix.columns] } }
            }
        val nullSpace =
            (0 until matrix.columns).filter { it !in pivots }.map { free ->
                List(matrix.columns) { j ->
                    val pivot = pivots.indexOf(j)
                    when {
                        j == free -> Rational.ONE
                        pivot >= 0 -> -rows[pivot][free]
                        else -> Rational.ZERO
                    }
                }
            }
        return LinearSystemSolution(particular, nullSpace)
    }
}
