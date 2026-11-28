package io.github.gciatto.ktconstraints.solve.spi.algebra

import io.github.gciatto.ktconstraints.core.Expr
import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.Variable
import io.github.gciatto.ktconstraints.core.VariableId
import io.github.gciatto.ktconstraints.core.bool.BoolExpr
import io.github.gciatto.ktconstraints.core.bool.BoolLiteral
import io.github.gciatto.ktconstraints.core.bool.BoolNot
import io.github.gciatto.ktconstraints.core.bool.BoolToInt
import io.github.gciatto.ktconstraints.core.bool.BoolVar
import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.core.integer.IntToReal
import io.github.gciatto.ktconstraints.core.integer.IntVar
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntDifference
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntNegation
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntProduct
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntSum
import io.github.gciatto.ktconstraints.core.integer.arithmetic.LinearSum
import io.github.gciatto.ktconstraints.core.real.RealLiteral
import io.github.gciatto.ktconstraints.core.real.RealVar
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealDifference
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealNegation
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealProduct
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealScale
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealSum

/**
 * Normalizes integer and real expressions into exact [Polynomial]s of degree at most two over column indices, given
 * by [index]; every construct it cannot normalize is added to [unsupported], with the reason.
 */
class PolynomialNormalizer(
    private val index: (VariableId) -> Int?,
    /** Reasons for every expression that has no polynomial of degree at most two. */
    val unsupported: MutableSet<String> = linkedSetOf(),
) {
    /** The exact polynomial of degree at most two of [expression], or null after reporting why there is none. */
    fun polynomial(expression: Expr): Polynomial? =
        when (expression) {
            is IntLiteral -> Polynomial.of(Affine.of(Rational.of(expression.value)))
            is RealLiteral -> Polynomial.of(Affine.of(expression.value))
            is IntVar -> Polynomial.of(column(expression))
            is RealVar -> Polynomial.of(column(expression))
            is LinearSum -> linearSum(expression)
            is IntSum -> both(expression.left, expression.right) { l, r -> l + r }
            is RealSum -> both(expression.left, expression.right) { l, r -> l + r }
            is IntDifference -> both(expression.left, expression.right) { l, r -> l - r }
            is RealDifference -> both(expression.left, expression.right) { l, r -> l - r }
            is IntNegation -> polynomial(expression.operand)?.times(Rational.of(-1))
            is RealNegation -> polynomial(expression.operand)?.times(Rational.of(-1))
            is RealScale -> polynomial(expression.operand)?.times(expression.coefficient)
            is IntToReal -> polynomial(expression.operand)
            is IntProduct -> product(expression, expression.left, expression.right)
            is RealProduct -> product(expression, expression.left, expression.right)
            is BoolToInt -> indicator(expression.operand)?.let { Polynomial.of(it) }
            else -> null.also { unsupported += "Non-linear expression: ${name(expression)}" }
        }

    private fun linearSum(expression: LinearSum): Polynomial? {
        val terms = expression.terms.map { polynomial(it) }
        if (terms.any { it == null }) return null
        return terms.zip(expression.coefficients).fold(Polynomial.of(Affine.of(Rational.of(expression.constant)))) { total, (term, c) ->
            total + requireNotNull(term) * Rational.of(c)
        }
    }

    private fun product(
        expression: Expr,
        leftFactor: Expr,
        rightFactor: Expr,
    ): Polynomial? {
        val left = polynomial(leftFactor) ?: return null
        val right = polynomial(rightFactor) ?: return null
        return (left * right) ?: null.also { unsupported += "Polynomial of degree above two: ${name(expression)}" }
    }

    /** `[b]` for a Boolean variable `b`, or `1 − [b]` for its negation; other reified formulas are not linear. */
    private fun indicator(operand: BoolExpr): Affine? =
        when {
            operand is BoolVar -> column(operand)
            operand is BoolNot && operand.operand is BoolVar -> Affine.of(Rational.ONE) - column(operand.operand as BoolVar)
            operand is BoolLiteral -> Affine.of(if (operand.value) Rational.ONE else Rational.ZERO)
            else -> null.also { unsupported += "Reified relation: ${name(operand)}" }
        }

    private inline fun both(
        left: Expr,
        right: Expr,
        combine: (Polynomial, Polynomial) -> Polynomial,
    ): Polynomial? {
        val l = polynomial(left)
        val r = polynomial(right)
        return if (l == null || r == null) null else combine(l, r)
    }

    private fun column(variable: Variable): Affine = Affine.of(requireNotNull(index(variable.id)) { "Foreign variable ${variable.name}" })

    private fun name(expression: Expr): String = expression::class.simpleName ?: expression.toString()
}
