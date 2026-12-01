package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.linear.LinearRelation
import io.github.gciatto.ktconstraints.solve.linear.LinearRow
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.spi.algebra.Convexity

/** Canonical minimization data; inequalities are rows followed by each column's lower and upper bound. */
internal class QuadraticProblem(
    program: QuadraticProgram,
    /** Tightened column bounds for a node; omitted sides retain the program bounds. */
    bounds: Map<Int, Pair<Rational?, Rational?>> = emptyMap(),
    /** Whether integer columns are treated as continuous in this node. */
    relaxIntegers: Boolean = false,
) {
    /** Number of decision columns. */
    val size = program.columns.size

    /** Converts the source objective to minimization. */
    private val sign = if (program.objective?.maximize == true) Rational.of(-1) else Rational.ONE

    /** Upper triangle of the minimization Hessian. */
    val hessian =
        program.objective
            ?.hessian
            .orEmpty()
            .mapValues { it.value * sign }

    /** Linear minimization coefficients by column. */
    val costs = List(size) { (program.objective?.terms?.get(it) ?: Rational.ZERO) * sign }

    /** Non-strict rows and effective node bounds in certificate order. */
    val inequalities =
        program.rows.filter { it.relation == LinearRelation.LESS_OR_EQUAL } +
            program.columns.flatMapIndexed { i, column ->
                listOfNotNull(
                    (bounds[i]?.first ?: column.lower)?.let { LinearRow(mapOf(i to -Rational.ONE), LinearRelation.LESS_OR_EQUAL, -it) },
                    (bounds[i]?.second ?: column.upper)?.let { LinearRow(mapOf(i to Rational.ONE), LinearRelation.LESS_OR_EQUAL, it) },
                )
            }

    /** Equality rows in source order. */
    val equalities = program.rows.filter { it.relation == LinearRelation.EQUAL }

    /** Whether the requested relaxation has supported rows and integrality semantics. */
    val supported = (relaxIntegers || !program.hasIntegers) && !program.hasStrictRows

    /** Whether the minimization Hessian is positive semidefinite. */
    val convex = Convexity.of(hessian, size) in setOf(Convexity.LINEAR, Convexity.CONVEX, Convexity.STRICTLY_CONVEX)

    /** Symmetric Hessian entry, zero when absent. */
    fun q(
        i: Int,
        j: Int,
    ): Rational = hessian[minOf(i, j) to maxOf(i, j)] ?: Rational.ZERO

    /** Exact Hessian-vector product. */
    fun product(x: List<Rational>): List<Rational> =
        List(size) { i -> (0 until size).fold(Rational.ZERO) { sum, j -> sum + q(i, j) * x[j] } }

    /** Exact linear row activity. */
    fun along(
        row: LinearRow,
        x: List<Rational>,
    ): Rational = row.terms.entries.fold(Rational.ZERO) { sum, (j, a) -> sum + a * x[j] }

    /** Checks all effective node rows and bounds exactly. */
    fun feasible(x: List<Rational>): Boolean =
        x.size == size &&
            inequalities.all { along(it, x) <= it.rhs } &&
            equalities.all { along(it, x) == it.rhs }
}
