package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational

/** Certified reference outcomes; unknown carries no mathematical claim. */
internal sealed interface QpResult {
    data class Certificate(
        val lambda: List<Rational>,
        val mu: List<Rational>,
    )

    data class Optimal(
        val x: List<Rational>,
        val objective: Rational,
        val certificate: Certificate,
    ) : QpResult

    data class Infeasible(
        val lambda: List<Rational>,
        val mu: List<Rational>,
    ) : QpResult

    data class Unbounded(
        val x: List<Rational>,
        val r: List<Rational>,
    ) : QpResult

    data object Unknown : QpResult
}
