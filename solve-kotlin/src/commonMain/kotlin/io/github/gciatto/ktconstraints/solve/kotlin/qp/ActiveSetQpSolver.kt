package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.kotlin.lp.SimplexStopped
import io.github.gciatto.ktconstraints.solve.kotlin.math.GaussianElimination
import io.github.gciatto.ktconstraints.solve.kotlin.math.RationalMatrix
import io.github.gciatto.ktconstraints.solve.linear.LinearRow
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram

/** Exact primal active-set optimization; every mathematical outcome is independently certified. */
internal class ActiveSetQpSolver private constructor(
    /** Original objective, used for exact returned objective values. */
    private val program: QuadraticProgram,
    /** Continuous node data used by both search and certificate checks. */
    private val problem: QuadraticProblem,
    /** Cooperative interruption probe. */
    private val stopped: () -> Boolean,
) {
    /** Independent active inequality indices in certificate order. */
    private val active = mutableListOf<Int>()

    /** Current feasible primal point. */
    private var x = emptyList<Rational>()

    /** Working inequalities followed by all equalities. */
    private val working: List<LinearRow> get() = active.map { problem.inequalities[it] } + problem.equalities

    /** Finds a feasible start and runs at most the requested number of iterations. */
    private fun solve(iterationBudget: Int): QpResult {
        require(problem.supported && problem.convex) { "Active-set QP requires a convex continuous program without strict rows" }
        val feasible = QuadraticFeasibility.simplex(problem.size, problem.inequalities + problem.equalities, stopped)
        if (!feasible.check()) return QuadraticFeasibility.refutation(program, problem, feasible)
        x = List(problem.size) { feasible.valueOf(it).real }
        problem.inequalities.indices.forEach { i ->
            if (problem.along(problem.inequalities[i], x) == problem.inequalities[i].rhs) addIndependent(i)
        }
        repeat(iterationBudget) {
            if (stopped()) throw SimplexStopped()
            val result = iterate()
            if (result != null) return result
        }
        return QpResult.Unknown
    }

    /** Takes an active-set step or returns certified terminal evidence. */
    private fun iterate(): QpResult? {
        val gradient = problem.product(x).mapIndexed { i, value -> value + problem.costs[i] }
        val solution = kkt(gradient) ?: return nullStep(gradient)
        val step = solution.take(problem.size)
        return when {
            step.all { it == Rational.ZERO } -> stationary(solution.drop(problem.size))
            dot(gradient, step) < Rational.ZERO -> advance(step, Rational.ONE)
            else -> {
                // A zero-curvature KKT step can move between optima without changing stationarity at x.
                val direction = nullDirection(gradient)
                if (direction == null) stationary(solution.drop(problem.size)) else advance(direction, null)
            }
        }
    }

    /** Solves the equality-constrained Newton equations exactly. */
    private fun kkt(gradient: List<Rational>): List<Rational>? {
        val rows = working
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
        return GaussianElimination.solve(matrix, gradient.map { -it } + List(rows.size) { Rational.ZERO }).particular
    }

    /** Finds descent in a zero-curvature direction when KKT is singular. */
    private fun nullStep(gradient: List<Rational>): QpResult? {
        val direction = nullDirection(gradient) ?: return QpResult.Unknown
        return advance(direction, null)
    }

    /** Finds a Hessian-kernel descent direction tangent to working rows. */
    private fun nullDirection(gradient: List<Rational>): List<Rational>? {
        val rows = working
        val n = problem.size
        val matrix =
            RationalMatrix.of(
                n + rows.size,
                n,
                (0 until n).flatMap { i -> List(n) { j -> problem.q(i, j) } } +
                    rows.flatMap { row -> List(n) { row.terms[it] ?: Rational.ZERO } },
            )
        val kernel = GaussianElimination.solve(matrix, List(matrix.rows) { Rational.ZERO }).nullSpace
        val direction = kernel.firstOrNull { dot(gradient, it) != Rational.ZERO } ?: return null
        return if (dot(gradient, direction) < Rational.ZERO) direction else direction.map { -it }
    }

    /** Moves to the nearest blocker, or certifies an unbounded recession ray. */
    private fun advance(
        direction: List<Rational>,
        maximum: Rational?,
    ): QpResult? {
        var alpha = maximum
        var blocker: Int? = null
        for (i in problem.inequalities.indices) {
            if (i in active) continue
            val row = problem.inequalities[i]
            val rate = problem.along(row, direction)
            if (rate <= Rational.ZERO) continue
            val step = (row.rhs - problem.along(row, x)) / rate
            if (alpha == null || step < alpha) {
                alpha = step
                blocker = i
            }
        }
        val length =
            alpha ?: return if (QuadraticCertificates.unbounded(program, x, direction, problem)) {
                QpResult.Unbounded(x, direction)
            } else {
                QpResult.Unknown
            }
        x = x.indices.map { x[it] + length * direction[it] }
        if (blocker != null) addIndependent(blocker)
        return null
    }

    /** Drops a negative multiplier or checks exact KKT optimality. */
    private fun stationary(multipliers: List<Rational>): QpResult? {
        val drop =
            active.indices
                .filter { multipliers[it] < Rational.ZERO }
                .minWithOrNull(compareBy<Int> { multipliers[it] }.thenBy { active[it] })
        if (drop != null) {
            active.removeAt(drop)
            return null
        }
        val lambda = MutableList(problem.inequalities.size) { Rational.ZERO }
        active.forEachIndexed { i, row -> lambda[row] = multipliers[i] }
        val mu = multipliers.drop(active.size)
        return if (QuadraticCertificates.optimal(program, x, lambda, mu, problem)) {
            QpResult.Optimal(x, program.objective?.evaluate(x) ?: Rational.ZERO, QpResult.Certificate(lambda, mu))
        } else {
            QpResult.Unknown
        }
    }

    /** Adds a blocking inequality only when it increases working-row rank. */
    private fun addIndependent(index: Int) {
        val rows = working
        val matrix =
            RationalMatrix.of(
                rows.size,
                problem.size,
                rows.flatMap { row -> List(problem.size) { row.terms[it] ?: Rational.ZERO } },
            )
        val kernel = GaussianElimination.solve(matrix, List(rows.size) { Rational.ZERO }).nullSpace
        if (kernel.any { problem.along(problem.inequalities[index], it) != Rational.ZERO }) {
            active += index
            active.sort()
        }
    }

    /** Exact scalar product. */
    private fun dot(
        left: List<Rational>,
        right: List<Rational>,
    ): Rational = left.indices.fold(Rational.ZERO) { sum, i -> sum + left[i] * right[i] }

    /** Exact continuous-relaxation entry point. */
    companion object {
        /** Rejects unsupported programs and returns unknown when [iterationBudget] iterations are exhausted. */
        fun solve(
            program: QuadraticProgram,
            iterationBudget: Int = 10_000,
            problem: QuadraticProblem = QuadraticProblem(program),
            stopped: () -> Boolean = { false },
        ): QpResult {
            require(iterationBudget >= 0) { "Iteration budget must be nonnegative" }
            return ActiveSetQpSolver(program, problem, stopped).solve(iterationBudget)
        }
    }
}
