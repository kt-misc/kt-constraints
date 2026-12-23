package io.github.gciatto.ktconstraints.solve.linear

import io.github.gciatto.ktconstraints.core.Expr
import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.Variable
import io.github.gciatto.ktconstraints.core.VariableId
import io.github.gciatto.ktconstraints.core.bool.BoolAnd
import io.github.gciatto.ktconstraints.core.bool.BoolExpr
import io.github.gciatto.ktconstraints.core.bool.BoolLiteral
import io.github.gciatto.ktconstraints.core.bool.BoolNot
import io.github.gciatto.ktconstraints.core.bool.BoolVar
import io.github.gciatto.ktconstraints.core.integer.IntExpr
import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.core.integer.IntVar
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntSum
import io.github.gciatto.ktconstraints.core.integer.relation.IntEquality
import io.github.gciatto.ktconstraints.core.integer.relation.IntLessOrEqual
import io.github.gciatto.ktconstraints.core.integer.relation.IntLessThan
import io.github.gciatto.ktconstraints.core.real.RealExpr
import io.github.gciatto.ktconstraints.core.real.RealVar
import io.github.gciatto.ktconstraints.core.real.relation.RealEquality
import io.github.gciatto.ktconstraints.core.real.relation.RealLessOrEqual
import io.github.gciatto.ktconstraints.core.real.relation.RealLessThan
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.model.isReal
import io.github.gciatto.ktconstraints.solve.spi.algebra.Affine
import io.github.gciatto.ktconstraints.solve.spi.algebra.Polynomial
import io.github.gciatto.ktconstraints.solve.spi.algebra.PolynomialNormalizer

/** One walk of a model into columns, rows and objective; [unsupported] lists every construct outside the fragment. */
internal class LinearTranslation(
    private val model: ConstraintModel,
    quadraticObjective: Boolean = false,
) {
    val unsupported = linkedSetOf<String>()
    private val index: Map<VariableId, Int> = model.variables.withIndex().associate { (i, v) -> v.id to i }
    private val normalizer = PolynomialNormalizer({ index[it] }, unsupported)
    private val columns: List<LinearColumn?> = model.variables.map { column(it) }
    private val rows = mutableListOf<LinearRow>()
    private val goal: Polynomial? =
        model.objective?.let {
            if (quadraticObjective) {
                normalizer.polynomial(
                    it.expression,
                )
            } else {
                affine(it.expression)?.let(Polynomial::of)
            }
        }

    init {
        model.constraints.forEach { constraint(it) }
    }

    fun program(): LinearProgram {
        val objective =
            model.objective?.let {
                requireNotNull(goal).linear.let { linear ->
                    LinearObjective(linear.terms, linear.constant, it.maximize, it.isReal)
                }
            }
        return LinearProgram(columns.map { requireNotNull(it) }, rows.toList(), objective)
    }

    fun quadraticProgram(): QuadraticProgram {
        val objective = model.objective?.let { QuadraticObjective.of(requireNotNull(goal), it.maximize, it.isReal) }
        return QuadraticProgram(columns.map { requireNotNull(it) }, rows.toList(), objective)
    }

    private fun column(variable: Variable): LinearColumn? =
        when (variable) {
            is BoolVar -> LinearColumn(variable, integer = true, lower = Rational.ZERO, upper = Rational.ONE)
            is RealVar -> LinearColumn(variable, integer = false, lower = null, upper = null)
            is IntVar -> {
                val intervals = variable.domain.intervals
                when {
                    intervals.isEmpty() -> LinearColumn(variable, integer = true, lower = Rational.ONE, upper = Rational.ZERO)
                    intervals.size > 1 -> null.also { unsupported += "Integer domain with holes: ${variable.name}" }
                    else -> LinearColumn(variable, true, Rational.of(intervals.single().min), Rational.of(intervals.single().max))
                }
            }
            else -> null.also { unsupported += "Unsupported variable sort: ${variable.name}" }
        }

    /** Adds the rows of a top-level [constraint], descending through conjunctions. */
    private fun constraint(constraint: BoolExpr) {
        when (constraint) {
            is BoolAnd -> {
                constraint(constraint.left)
                constraint(constraint.right)
            }
            is BoolLiteral -> if (!constraint.value) row(Affine.ZERO, LinearRelation.LESS_OR_EQUAL, Affine.of(Rational.of(-1)))
            is BoolVar -> row(column(constraint), LinearRelation.EQUAL, Affine.of(Rational.ONE))
            is BoolNot ->
                if (constraint.operand is BoolVar) {
                    row(column(constraint.operand as BoolVar), LinearRelation.EQUAL, Affine.ZERO)
                } else {
                    unsupported += "Negated relation: ${name(constraint.operand)}"
                }
            is IntEquality -> integerRow(constraint.left, LinearRelation.EQUAL, constraint.right)
            is IntLessOrEqual -> integerRow(constraint.left, LinearRelation.LESS_OR_EQUAL, constraint.right)
            // Integer terms take integer values, so a strict inequality is exactly `left ≤ right − 1`.
            is IntLessThan -> integerRow(constraint.left, LinearRelation.LESS_OR_EQUAL, IntSum(constraint.right, IntLiteral(-1)))
            is RealEquality -> realRow(constraint.left, LinearRelation.EQUAL, constraint.right)
            is RealLessOrEqual -> realRow(constraint.left, LinearRelation.LESS_OR_EQUAL, constraint.right)
            is RealLessThan -> realRow(constraint.left, LinearRelation.LESS, constraint.right)
            else -> unsupported += "Non-linear constraint: ${name(constraint)}"
        }
    }

    private fun integerRow(
        left: IntExpr,
        relation: LinearRelation,
        right: IntExpr,
    ) = row(affine(left), relation, affine(right))

    private fun realRow(
        left: RealExpr,
        relation: LinearRelation,
        right: RealExpr,
    ) = row(affine(left), relation, affine(right))

    private fun row(
        left: Affine?,
        relation: LinearRelation,
        right: Affine?,
    ) {
        if (left == null || right == null) return
        val difference = left - right
        rows += LinearRow(difference.terms, relation, -difference.constant)
    }

    private fun column(variable: BoolVar): Affine = Affine.of(requireNotNull(index[variable.id]) { "Foreign variable ${variable.name}" })

    /** The exact affine form of an integer or real [expression], or null after reporting why it is not linear. */
    private fun affine(expression: Expr): Affine? {
        val polynomial = normalizer.polynomial(expression) ?: return null
        if (polynomial.isAffine) return polynomial.linear
        unsupported += "Product of variables: ${name(expression)}"
        return null
    }

    private fun name(expression: Expr): String = expression::class.simpleName ?: expression.toString()
}
