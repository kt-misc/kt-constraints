package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.kotlin.lp.DeltaRational
import io.github.gciatto.ktconstraints.solve.kotlin.lp.Simplex
import io.github.gciatto.ktconstraints.solve.linear.LinearRelation
import io.github.gciatto.ktconstraints.solve.linear.LinearRow
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram

/** Shared exact LP feasibility and verified Farkas evidence for continuous quadratic programs. */
internal object QuadraticFeasibility {
    /** Extracts and independently checks a Farkas vector for the effective node. */
    fun refutation(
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
        return if (QuadraticCertificates.infeasible(program, lambda, mu, problem)) QpResult.Infeasible(lambda, mu) else QpResult.Unknown
    }

    /** Builds an exact continuous feasibility simplex for the supplied rows. */
    fun simplex(
        size: Int,
        rows: List<LinearRow>,
        stopped: () -> Boolean = { false },
    ): Simplex =
        Simplex(size, rows.map { it.terms }, stopped = stopped).also { simplex ->
            rows.forEachIndexed { i, row ->
                val rhs = DeltaRational.of(row.rhs)
                simplex.bound(size + i, if (row.relation == LinearRelation.EQUAL) rhs else null, rhs)
            }
        }
}
