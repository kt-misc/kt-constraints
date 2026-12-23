package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram

/**
 * Independent exact continuous-QP checks. Strict rows and unrelaxed integer columns return false.
 * Multipliers follow inequality rows, then column bounds (lower before upper); equalities follow row order.
 * Maximization is negated once by [QuadraticProblem].
 */
internal object QuadraticCertificates {
    /** Checks exact primal feasibility, stationarity and complementary slackness for the effective node. */
    fun optimal(
        program: QuadraticProgram,
        x: List<Rational>,
        lambda: List<Rational>,
        mu: List<Rational>,
        problem: QuadraticProblem = QuadraticProblem(program),
    ): Boolean {
        if (!problem.supported || !problem.convex || !problem.feasible(x) || !multipliers(problem, lambda, mu)) return false
        val gradient = problem.product(x)
        val stationary = (0 until problem.size).all { j -> gradient[j] + problem.costs[j] + dual(problem, lambda, mu, j) == Rational.ZERO }
        return stationary &&
            problem.inequalities.indices.all { i ->
                lambda[i] * (problem.along(problem.inequalities[i], x) - problem.inequalities[i].rhs) == Rational.ZERO
            }
    }

    /** Checks a feasible point and a cost-improving feasible ray in the Hessian kernel. */
    fun unbounded(
        program: QuadraticProgram,
        x: List<Rational>,
        ray: List<Rational>,
        problem: QuadraticProblem = QuadraticProblem(program),
    ): Boolean {
        if (!problem.supported || !problem.convex || !problem.feasible(x) || ray.size != problem.size) return false
        return problem.inequalities.all { problem.along(it, ray) <= Rational.ZERO } &&
            problem.equalities.all { problem.along(it, ray) == Rational.ZERO } &&
            problem.product(ray).all { it == Rational.ZERO } &&
            ray.indices.fold(Rational.ZERO) { sum, j -> sum + problem.costs[j] * ray[j] } < Rational.ZERO
    }

    /** Farkas refutation of the linear feasible region; equality multipliers may have either sign. */
    fun infeasible(
        program: QuadraticProgram,
        lambda: List<Rational>,
        mu: List<Rational>,
        problem: QuadraticProblem = QuadraticProblem(program),
    ): Boolean {
        if (!problem.supported || !multipliers(problem, lambda, mu)) return false
        val bound =
            problem.inequalities.indices.fold(Rational.ZERO) { sum, i -> sum + lambda[i] * problem.inequalities[i].rhs } +
                problem.equalities.indices.fold(Rational.ZERO) { sum, i -> sum + mu[i] * problem.equalities[i].rhs }
        return bound < Rational.ZERO && (0 until problem.size).all { dual(problem, lambda, mu, it) == Rational.ZERO }
    }

    /** Checks certificate dimensions and inequality multiplier signs. */
    private fun multipliers(
        problem: QuadraticProblem,
        lambda: List<Rational>,
        mu: List<Rational>,
    ): Boolean = lambda.size == problem.inequalities.size && mu.size == problem.equalities.size && lambda.all { it >= Rational.ZERO }

    /** Linear combination of constraint coefficients for one column. */
    private fun dual(
        problem: QuadraticProblem,
        lambda: List<Rational>,
        mu: List<Rational>,
        j: Int,
    ): Rational =
        problem.inequalities.indices.fold(
            Rational.ZERO,
        ) { sum, i -> sum + lambda[i] * (problem.inequalities[i].terms[j] ?: Rational.ZERO) } +
            problem.equalities.indices.fold(Rational.ZERO) { sum, i -> sum + mu[i] * (problem.equalities[i].terms[j] ?: Rational.ZERO) }
}
