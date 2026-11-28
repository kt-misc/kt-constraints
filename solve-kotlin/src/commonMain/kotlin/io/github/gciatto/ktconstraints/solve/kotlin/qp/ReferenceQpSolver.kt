package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.kotlin.lp.DeltaRational
import io.github.gciatto.ktconstraints.solve.kotlin.lp.Simplex
import io.github.gciatto.ktconstraints.solve.kotlin.math.GaussianElimination
import io.github.gciatto.ktconstraints.solve.kotlin.math.RationalMatrix
import io.github.gciatto.ktconstraints.solve.linear.LinearRelation
import io.github.gciatto.ktconstraints.solve.linear.LinearRow
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram

/** Small exact oracle, enumerating at most ten inequalities including column bounds. */
internal object ReferenceQpSolver {
    /** Rejects integer columns, strict rows and objectives that are nonconvex in their optimization direction. */
    fun solve(program: QuadraticProgram): QpResult {
        val problem = QuadraticProblem(program)
        require(problem.supported && problem.convex) { "Reference QP requires a convex continuous program without strict rows" }
        val rows = problem.inequalities + problem.equalities
        val feasible = simplex(problem.size, rows)
        if (!feasible.check()) return refutation(program, problem, feasible)
        if (problem.inequalities.size > MAX_INEQUALITIES) return QpResult.Unknown
        for (mask in 0 until (1 shl problem.inequalities.size)) {
            val active = problem.inequalities.indices.filter { mask and (1 shl it) != 0 }
            val candidate = candidate(problem, active) ?: continue
            if (QuadraticCertificates.optimal(program, candidate.x, candidate.certificate.lambda, candidate.certificate.mu)) {
                return candidate.copy(objective = program.objective?.evaluate(candidate.x) ?: Rational.ZERO)
            }
        }
        val x = List(problem.size) { feasible.valueOf(it).real }
        return recession(program, problem, x)
    }

    private fun candidate(
        problem: QuadraticProblem,
        active: List<Int>,
    ): QpResult.Optimal? {
        val working = active.map { problem.inequalities[it] } + problem.equalities
        val n = problem.size
        val size = n + working.size
        val matrix =
            RationalMatrix.of(
                size,
                size,
                (0 until size).flatMap { i ->
                    List(size) { j ->
                        when {
                            i < n && j < n -> problem.q(i, j)
                            i < n -> working[j - n].terms[i] ?: Rational.ZERO
                            j < n -> working[i - n].terms[j] ?: Rational.ZERO
                            else -> Rational.ZERO
                        }
                    }
                },
            )
        val solution = GaussianElimination.solve(matrix, problem.costs.map { -it } + working.map { it.rhs }).particular ?: return null
        val lambda = MutableList(problem.inequalities.size) { Rational.ZERO }
        active.forEachIndexed { i, row -> lambda[row] = solution[n + i] }
        return QpResult.Optimal(
            solution.take(n),
            Rational.ZERO,
            QpResult.Certificate(lambda, solution.drop(n + active.size)),
        )
    }

    private fun refutation(
        program: QuadraticProgram,
        problem: QuadraticProblem,
        simplex: Simplex,
    ): QpResult {
        val lambda = MutableList(problem.inequalities.size) { Rational.ZERO }
        val mu = MutableList(problem.equalities.size) { Rational.ZERO }
        simplex.conflict.forEach { use ->
            val row = use.index - problem.size
            val multiplier = if (use.upper) use.multiplier else -use.multiplier
            if (row < lambda.size) lambda[row] += multiplier else mu[row - lambda.size] += multiplier
        }
        return if (QuadraticCertificates.infeasible(program, lambda, mu)) QpResult.Infeasible(lambda, mu) else QpResult.Unknown
    }

    private fun recession(
        program: QuadraticProgram,
        problem: QuadraticProblem,
        x: List<Rational>,
    ): QpResult {
        val rows =
            (problem.inequalities + problem.equalities).map { it.copy(rhs = Rational.ZERO) } +
                List(problem.size) { i ->
                    LinearRow(
                        (0 until problem.size)
                            .associateWith { j ->
                                problem.q(i, j)
                            }.filterValues { it != Rational.ZERO },
                        LinearRelation.EQUAL,
                        Rational.ZERO,
                    )
                }
        val directions = simplex(problem.size, rows)
        repeat(problem.size) { directions.bound(it, DeltaRational.of(-Rational.ONE), DeltaRational.of(Rational.ONE)) }
        if (!directions.check()) return QpResult.Unknown
        val objective = problem.costs.indices.associateWith { -problem.costs[it] }
        if (!directions.maximize(objective)) return QpResult.Unknown
        val ray = List(problem.size) { directions.valueOf(it).real }
        return if (QuadraticCertificates.unbounded(program, x, ray)) QpResult.Unbounded(x, ray) else QpResult.Unknown
    }

    private fun simplex(
        size: Int,
        rows: List<LinearRow>,
    ): Simplex =
        Simplex(size, rows.map { it.terms }).also { simplex ->
            rows.forEachIndexed { i, row ->
                val rhs = DeltaRational.of(row.rhs)
                simplex.bound(size + i, if (row.relation == LinearRelation.EQUAL) rhs else null, rhs)
            }
        }

    private const val MAX_INEQUALITIES = 10
}
