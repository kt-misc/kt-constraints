package io.github.gciatto.ktconstraints.solve.linear

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.spi.algebra.Convexity
import io.github.gciatto.ktconstraints.solve.spi.exception.UnsupportedModelException
import io.github.gciatto.ktconstraints.solve.spi.support.SupportReport

/**
 * An exact quadratic or mixed-integer quadratic program: the columns and rows of a [LinearProgram], with an objective
 * of degree at most two. It represents the model exactly.
 */
class QuadraticProgram internal constructor(
    /** Decision columns, one per model variable. */
    val columns: List<LinearColumn>,
    /** Linear constraint rows. */
    val rows: List<LinearRow>,
    /** Objective, or null for satisfaction. */
    val objective: QuadraticObjective?,
) {
    /** Whether any column must be integral, making this a mixed-integer program. */
    val hasIntegers: Boolean get() = columns.any { it.integer }

    /** This program without the Hessian: the same columns and rows, with the linear part of the objective. */
    val linear: LinearProgram
        get() = LinearProgram(columns, rows, objective?.let { LinearObjective(it.terms, it.constant, it.maximize, it.real) })

    /** Whether any row is a strict inequality. */
    val hasStrictRows: Boolean get() = rows.any { it.relation == LinearRelation.LESS }

    /** The exact shape of the objective over every column, ignoring constraints; [Convexity.LINEAR] without one. */
    val convexity: Convexity by lazy { objective?.let { Convexity.of(it.hessian, columns.size) } ?: Convexity.LINEAR }

    /** Whether optimizing is a convex problem: minimizing a convex, or maximizing a concave, objective. */
    val isConvex: Boolean
        get() =
            when (convexity) {
                Convexity.LINEAR -> true
                Convexity.STRICTLY_CONVEX, Convexity.CONVEX -> objective?.maximize == false
                Convexity.STRICTLY_CONCAVE, Convexity.CONCAVE -> objective?.maximize == true
                Convexity.INDEFINITE -> false
            }

    /** Translation of models. */
    companion object {
        /** The exact program of [model]; fails with every unsupported construct when it is not quadratic. */
        fun of(model: ConstraintModel): QuadraticProgram {
            val translation = LinearTranslation(model, quadraticObjective = true)
            if (translation.unsupported.isNotEmpty()) throw UnsupportedModelException(SupportReport(translation.unsupported))
            return translation.quadraticProgram()
        }

        /** Whether [model] is a quadratic program, with every construct that is not. */
        fun report(model: ConstraintModel): SupportReport = SupportReport(LinearTranslation(model, quadraticObjective = true).unsupported)
    }
}
