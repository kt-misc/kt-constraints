package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.linear.LinearRelation
import io.github.gciatto.ktconstraints.solve.linear.LinearRow
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.spi.algebra.Convexity

/** Canonical minimization data; inequalities are rows followed by each column's lower and upper bound. */
internal class QuadraticProblem(
    program: QuadraticProgram,
) {
    val size = program.columns.size
    private val sign = if (program.objective?.maximize == true) Rational.of(-1) else Rational.ONE
    val hessian =
        program.objective
            ?.hessian
            .orEmpty()
            .mapValues { it.value * sign }
    val costs = List(size) { (program.objective?.terms?.get(it) ?: Rational.ZERO) * sign }
    val inequalities =
        program.rows.filter { it.relation == LinearRelation.LESS_OR_EQUAL } +
            program.columns.flatMapIndexed { i, column ->
                listOfNotNull(
                    column.lower?.let { LinearRow(mapOf(i to -Rational.ONE), LinearRelation.LESS_OR_EQUAL, -it) },
                    column.upper?.let { LinearRow(mapOf(i to Rational.ONE), LinearRelation.LESS_OR_EQUAL, it) },
                )
            }
    val equalities = program.rows.filter { it.relation == LinearRelation.EQUAL }
    val supported = !program.hasIntegers && !program.hasStrictRows
    val convex = Convexity.of(hessian, size) in setOf(Convexity.LINEAR, Convexity.CONVEX, Convexity.STRICTLY_CONVEX)

    fun q(
        i: Int,
        j: Int,
    ): Rational = hessian[minOf(i, j) to maxOf(i, j)] ?: Rational.ZERO

    fun product(x: List<Rational>): List<Rational> =
        List(size) { i -> (0 until size).fold(Rational.ZERO) { sum, j -> sum + q(i, j) * x[j] } }

    fun along(
        row: LinearRow,
        x: List<Rational>,
    ): Rational = row.terms.entries.fold(Rational.ZERO) { sum, (j, a) -> sum + a * x[j] }

    fun feasible(x: List<Rational>): Boolean =
        x.size == size &&
            inequalities.all { along(it, x) <= it.rhs } &&
            equalities.all { along(it, x) == it.rhs }
}
