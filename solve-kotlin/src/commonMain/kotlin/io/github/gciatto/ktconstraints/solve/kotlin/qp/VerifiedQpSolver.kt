package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.kotlin.lp.SimplexStopped
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram

/** Floating working-set proposals, exact KKT reconstruction, certificate check, then exact fallback. */
internal class VerifiedQpSolver(
    private val program: QuadraticProgram,
    private val problem: QuadraticProblem = QuadraticProblem(program),
    private val stopped: () -> Boolean = { false },
) {
    /** Exact iterations used by fallback; a reconstructed optimum needs none. */
    var iterations: Int = 0
        private set

    /** Final working rows and exact point for child nodes. */
    var warmStart: QpWarmStart = QpWarmStart()
        private set

    /** Tries an exact reconstruction before spending exact active-set iterations. */
    suspend fun solve(
        iterationBudget: Int = 10_000,
        warmStart: QpWarmStart? = null,
        guess: List<Int>? = null,
    ): QpResult {
        require(iterationBudget >= 0) { "Iteration budget must be nonnegative" }
        require(problem.supported && problem.convex) { "Verified QP requires a convex continuous program without strict rows" }
        if (stopped()) throw SimplexStopped()
        val proposed = guess ?: FloatingActiveSetQpSolver(problem, stopped).activeSet(warmStart, iterationBudget)
        val optimum = if (iterationBudget > 0 && proposed != null) reconstruct(program, problem, proposed, stopped) else null
        if (stopped()) throw SimplexStopped()
        if (optimum != null) {
            this.warmStart = QpWarmStart(optimum.x, requireNotNull(proposed).map { problem.inequalities[it] })
            return optimum
        }
        val exact = ActiveSetQpSolver(program, problem, stopped)
        val hint =
            proposed
                ?.takeIf { indices -> indices.all { it in problem.inequalities.indices } }
                ?.let { QpWarmStart(warmStart?.point.orEmpty(), it.map { i -> problem.inequalities[i] }) } ?: warmStart
        val result = exact.solve(iterationBudget, hint)
        iterations += exact.iterations
        this.warmStart = exact.warmStart
        return result
    }

    companion object {
        /** Only a fully checked exact primal/dual solution can be accepted from a proposed working set. */
        suspend fun reconstruct(
            program: QuadraticProgram,
            problem: QuadraticProblem,
            active: List<Int>,
            stopped: () -> Boolean = { false },
        ): QpResult.Optimal? {
            if (active.distinct().size != active.size || active.any { it !in problem.inequalities.indices }) return null
            val rows = active.map { problem.inequalities[it] } + problem.equalities
            val solution = QuadraticKkt.solve(problem, rows, problem.costs.map { -it }, rows.map { it.rhs }, stopped) ?: return null
            val x = solution.take(problem.size)
            val lambda = MutableList(problem.inequalities.size) { Rational.ZERO }
            active.forEachIndexed { i, row -> lambda[row] = solution[problem.size + i] }
            val mu = solution.drop(problem.size + active.size)
            if (!QuadraticCertificates.optimal(program, x, lambda, mu, problem)) return null
            return QpResult.Optimal(x, program.objective?.evaluate(x) ?: Rational.ZERO, QpResult.Certificate(lambda, mu))
        }

        /** Exact semantics with a numerical proposal by default, including continuous MIQP node relaxations. */
        suspend fun solve(
            program: QuadraticProgram,
            iterationBudget: Int = 10_000,
            problem: QuadraticProblem = QuadraticProblem(program),
            stopped: () -> Boolean = { false },
            warmStart: QpWarmStart? = null,
            guess: List<Int>? = null,
        ): QpResult = VerifiedQpSolver(program, problem, stopped).solve(iterationBudget, warmStart, guess)
    }
}
