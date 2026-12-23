package io.github.gciatto.ktconstraints.js.expression
import io.github.gciatto.ktconstraints.core.integer.IntExpr

/** Immutable exact integer expression; constants come from [constant]. */
@Suppress("TooManyFunctions") // One method per integer operator, as in the Kotlin and Java APIs.
@JsExport
class IntExpression internal constructor(
    internal val expr: IntExpr,
) {
    /** Exact sum. */
    fun plus(other: IntExpression): IntExpression = IntExpression(expr + other.expr)

    /** Exact difference. */
    fun minus(other: IntExpression): IntExpression = IntExpression(expr - other.expr)

    /** Exact product. */
    fun times(other: IntExpression): IntExpression = IntExpression(expr * other.expr)

    /** Exact square. */
    fun square(): IntExpression = IntExpression(expr.square())

    /** Exact negation. */
    fun negate(): IntExpression = IntExpression(-expr)

    /** The same value as a real expression, for mixing with reals. */
    fun toReal(): RealExpression = RealExpression(expr.asRealExpr())

    /** Symbolic equality. */
    fun eq(other: IntExpression): BoolExpression = BoolExpression(expr eq other.expr)

    /** Symbolic disequality. */
    fun neq(other: IntExpression): BoolExpression = BoolExpression(expr neq other.expr)

    /** Symbolic strict ordering. */
    fun lt(other: IntExpression): BoolExpression = BoolExpression(expr lt other.expr)

    /** Symbolic non-strict ordering. */
    fun le(other: IntExpression): BoolExpression = BoolExpression(expr le other.expr)

    /** Symbolic reversed strict ordering. */
    fun gt(other: IntExpression): BoolExpression = BoolExpression(expr gt other.expr)

    /** Symbolic reversed non-strict ordering. */
    fun ge(other: IntExpression): BoolExpression = BoolExpression(expr ge other.expr)
}
