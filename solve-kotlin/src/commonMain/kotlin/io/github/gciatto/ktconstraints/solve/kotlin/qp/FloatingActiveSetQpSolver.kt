package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.kotlin.lp.SearchCheckpoint
import kotlin.math.abs

/** Bounded working-set search in doubles; numerical failures yield no proposal and never a mathematical status. */
internal class FloatingActiveSetQpSolver(
    private val problem: QuadraticProblem,
    private val stopped: () -> Boolean = { false },
) {
    private val n = problem.size
    private val rows = problem.inequalities + problem.equalities
    private val coefficients =
        rows.map { row ->
            DoubleArray(n) {
                approximateOrNaN(
                    row.terms[it] ?: Rational.ZERO,
                )
            }
        }
    private val rhs = rows.map { approximateOrNaN(it.rhs) }
    private val q = Array(n) { i -> DoubleArray(n) { j -> approximateOrNaN(problem.q(i, j)) } }
    private val costs = problem.costs.map { -approximateOrNaN(it) }

    /** Guesses tight inequality indices; all equalities are always included. */
    suspend fun activeSet(
        warmStart: QpWarmStart? = null,
        iterationBudget: Int = 10_000,
    ): List<Int>? {
        val checkpoint = SearchCheckpoint(stopped)
        val active =
            warmStart
                ?.active
                .orEmpty()
                .mapNotNull {
                    rows.indexOf(it).takeIf { i ->
                        i in problem.inequalities.indices
                    }
                }.distinct()
                .toMutableList()
        repeat(minOf(iterationBudget, ITERATION_FACTOR * (rows.size + n + 1))) {
            checkpoint.poll()
            val working = active + (problem.inequalities.size until rows.size)
            val solution = solve(working) ?: return null
            val drop = active.indices.minByOrNull { solution[n + it] }
            if (drop != null && solution[n + drop] < -TOLERANCE) {
                active.removeAt(drop)
            } else {
                val violated =
                    problem.inequalities.indices
                        .filter { it !in active }
                        .maxByOrNull { violation(it, solution) }
                if (violated == null || violation(violated, solution) <= TOLERANCE) return active.toList()
                active += violated
            }
        }
        return null
    }

    private fun violation(
        index: Int,
        x: DoubleArray,
    ): Double = (0 until n).sumOf { coefficients[index][it] * x[it] } - rhs[index]

    private suspend fun solve(working: List<Int>): DoubleArray? {
        val checkpoint = SearchCheckpoint(stopped)
        val size = n + working.size
        val matrix =
            Array(size) { i ->
                DoubleArray(size + 1) { j ->
                    when {
                        j == size -> if (i < n) costs[i] else rhs[working[i - n]]
                        i < n && j < n -> q[i][j]
                        i < n -> coefficients[working[j - n]][i]
                        j < n -> coefficients[working[i - n]][j]
                        else -> 0.0
                    }
                }
            }
        if (matrix.any { row -> row.any { !it.isFinite() } }) return null
        for (k in 0 until size) {
            checkpoint.poll()
            val pivot = (k until size).maxBy { abs(matrix[it][k]) }
            if (abs(matrix[pivot][k]) < PIVOT_TOLERANCE) return null
            matrix[k] = matrix[pivot].also { matrix[pivot] = matrix[k] }
            for (i in k + 1 until size) {
                val factor = matrix[i][k] / matrix[k][k]
                for (j in k + 1..size) matrix[i][j] -= factor * matrix[k][j]
            }
        }
        val x = DoubleArray(size)
        for (i in size - 1 downTo 0) {
            x[i] = (matrix[i][size] - (i + 1 until size).sumOf { matrix[i][it] * x[it] }) / matrix[i][i]
        }
        return x.takeIf { values -> values.all { it.isFinite() } }
    }

    // Nonfinite conversions invalidate the proposal rather than rejecting an exact program.
    private fun approximateOrNaN(value: Rational): Double = value.numerator.toDouble() / value.denominator.toDouble()

    private companion object {
        const val TOLERANCE = 1e-8
        const val PIVOT_TOLERANCE = 1e-12
        const val ITERATION_FACTOR = 10
    }
}
