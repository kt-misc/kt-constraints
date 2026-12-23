package io.github.gciatto.ktconstraints.core.real

import io.github.gciatto.ktconstraints.core.Expr
import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.Sort
import io.github.gciatto.ktconstraints.core.bool.BoolExpr
import io.github.gciatto.ktconstraints.core.bool.BoolNot
import io.github.gciatto.ktconstraints.core.integer.IntExpr
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealDifference
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealNegation
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealProduct
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealScale
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealSum
import io.github.gciatto.ktconstraints.core.real.relation.RealEquality
import io.github.gciatto.ktconstraints.core.real.relation.RealLessOrEqual
import io.github.gciatto.ktconstraints.core.real.relation.RealLessThan
import org.gciatto.kt.math.BigDecimal
import org.gciatto.kt.math.BigInteger

/** Exact mathematical real expression; sums, scalings and products keep ground values rational. */
interface RealExpr : Expr {
    override val sort: Sort get() = Sort.Real

    /** Creates an exact real sum. */
    operator fun plus(other: RealExpr): RealExpr = RealSum(this, other)

    /** Creates an exact real sum with an exact constant. */
    operator fun plus(value: Rational): RealExpr = plus(RealLiteral(value))

    /** Creates an exact real sum with an exact machine-integer constant. */
    operator fun plus(value: Long): RealExpr = plus(Rational.of(value))

    /** Creates an exact real sum with an exact machine-integer constant. */
    operator fun plus(value: Int): RealExpr = plus(value.toLong())

    /** Creates an exact real sum with the decimal number [value] is written as; see [Rational.of]. */
    operator fun plus(value: Double): RealExpr = plus(Rational.of(value))

    /** Creates an exact real sum with the decimal number [value] is written as; see [Rational.of]. */
    operator fun plus(value: Float): RealExpr = plus(Rational.of(value))

    /** Like the `Long` overload, for an arbitrary-precision integer constant. */
    operator fun plus(value: BigInteger): RealExpr = plus(Rational.of(value))

    /** Like the `Double` overload, for an exact decimal constant. */
    operator fun plus(value: BigDecimal): RealExpr = plus(Rational.of(value))

    /** Creates an exact real sum with the real value of an integer expression. */
    operator fun plus(other: IntExpr): RealExpr = plus(other.asRealExpr())

    /** Creates an exact real difference. */
    operator fun minus(other: RealExpr): RealExpr = RealDifference(this, other)

    /** Creates an exact real difference with an exact constant. */
    operator fun minus(value: Rational): RealExpr = minus(RealLiteral(value))

    /** Creates an exact real difference with an exact machine-integer constant. */
    operator fun minus(value: Long): RealExpr = minus(Rational.of(value))

    /** Creates an exact real difference with an exact machine-integer constant. */
    operator fun minus(value: Int): RealExpr = minus(value.toLong())

    /** Creates an exact real difference with the decimal number [value] is written as; see [Rational.of]. */
    operator fun minus(value: Double): RealExpr = minus(Rational.of(value))

    /** Creates an exact real difference with the decimal number [value] is written as; see [Rational.of]. */
    operator fun minus(value: Float): RealExpr = minus(Rational.of(value))

    /** Like the `Long` overload, for an arbitrary-precision integer constant. */
    operator fun minus(value: BigInteger): RealExpr = minus(Rational.of(value))

    /** Like the `Double` overload, for an exact decimal constant. */
    operator fun minus(value: BigDecimal): RealExpr = minus(Rational.of(value))

    /** Creates an exact real difference with the real value of an integer expression. */
    operator fun minus(other: IntExpr): RealExpr = minus(other.asRealExpr())

    /** Creates a symbolic real equality. */
    infix fun eq(other: RealExpr): BoolExpr = RealEquality(this, other)

    /** Creates a symbolic real equality with an exact constant. */
    infix fun eq(value: Rational): BoolExpr = eq(RealLiteral(value))

    /** Creates a symbolic real equality with an exact machine-integer constant. */
    infix fun eq(value: Long): BoolExpr = eq(Rational.of(value))

    /** Creates a symbolic real equality with an exact machine-integer constant. */
    infix fun eq(value: Int): BoolExpr = eq(value.toLong())

    /** Creates an exact real equality with the decimal number [value] is written as; see [Rational.of]. */
    infix fun eq(value: Double): BoolExpr = eq(Rational.of(value))

    /** Creates an exact real equality with the decimal number [value] is written as; see [Rational.of]. */
    infix fun eq(value: Float): BoolExpr = eq(Rational.of(value))

    /** Like the `Long` overload, for an arbitrary-precision integer constant. */
    infix fun eq(value: BigInteger): BoolExpr = eq(Rational.of(value))

    /** Like the `Double` overload, for an exact decimal constant. */
    infix fun eq(value: BigDecimal): BoolExpr = eq(Rational.of(value))

    /** Creates an exact real equality with the real value of an integer expression. */
    infix fun eq(other: IntExpr): BoolExpr = eq(other.asRealExpr())

    /** Creates a symbolic real disequality. */
    infix fun neq(other: RealExpr): BoolExpr = BoolNot(RealEquality(this, other))

    /** Creates a symbolic real disequality with an exact constant. */
    infix fun neq(value: Rational): BoolExpr = neq(RealLiteral(value))

    /** Creates a symbolic real disequality with an exact machine-integer constant. */
    infix fun neq(value: Long): BoolExpr = neq(Rational.of(value))

    /** Creates a symbolic real disequality with an exact machine-integer constant. */
    infix fun neq(value: Int): BoolExpr = neq(value.toLong())

    /** Creates an exact real disequality with the decimal number [value] is written as; see [Rational.of]. */
    infix fun neq(value: Double): BoolExpr = neq(Rational.of(value))

    /** Creates an exact real disequality with the decimal number [value] is written as; see [Rational.of]. */
    infix fun neq(value: Float): BoolExpr = neq(Rational.of(value))

    /** Like the `Long` overload, for an arbitrary-precision integer constant. */
    infix fun neq(value: BigInteger): BoolExpr = neq(Rational.of(value))

    /** Like the `Double` overload, for an exact decimal constant. */
    infix fun neq(value: BigDecimal): BoolExpr = neq(Rational.of(value))

    /** Creates an exact real disequality with the real value of an integer expression. */
    infix fun neq(other: IntExpr): BoolExpr = neq(other.asRealExpr())

    /** Creates a symbolic real strict ordering. */
    infix fun lt(other: RealExpr): BoolExpr = RealLessThan(this, other)

    /** Creates a symbolic real strict ordering with an exact constant. */
    infix fun lt(value: Rational): BoolExpr = lt(RealLiteral(value))

    /** Creates a symbolic real strict ordering with an exact machine-integer constant. */
    infix fun lt(value: Long): BoolExpr = lt(Rational.of(value))

    /** Creates a symbolic real strict ordering with an exact machine-integer constant. */
    infix fun lt(value: Int): BoolExpr = lt(value.toLong())

    /** Creates an exact real strict ordering with the decimal number [value] is written as; see [Rational.of]. */
    infix fun lt(value: Double): BoolExpr = lt(Rational.of(value))

    /** Creates an exact real strict ordering with the decimal number [value] is written as; see [Rational.of]. */
    infix fun lt(value: Float): BoolExpr = lt(Rational.of(value))

    /** Like the `Long` overload, for an arbitrary-precision integer constant. */
    infix fun lt(value: BigInteger): BoolExpr = lt(Rational.of(value))

    /** Like the `Double` overload, for an exact decimal constant. */
    infix fun lt(value: BigDecimal): BoolExpr = lt(Rational.of(value))

    /** Creates an exact real strict ordering with the real value of an integer expression. */
    infix fun lt(other: IntExpr): BoolExpr = lt(other.asRealExpr())

    /** Creates a symbolic real non-strict ordering. */
    infix fun le(other: RealExpr): BoolExpr = RealLessOrEqual(this, other)

    /** Creates a symbolic real non-strict ordering with an exact constant. */
    infix fun le(value: Rational): BoolExpr = le(RealLiteral(value))

    /** Creates a symbolic real non-strict ordering with an exact machine-integer constant. */
    infix fun le(value: Long): BoolExpr = le(Rational.of(value))

    /** Creates a symbolic real non-strict ordering with an exact machine-integer constant. */
    infix fun le(value: Int): BoolExpr = le(value.toLong())

    /** Creates an exact real non-strict ordering with the decimal number [value] is written as; see [Rational.of]. */
    infix fun le(value: Double): BoolExpr = le(Rational.of(value))

    /** Creates an exact real non-strict ordering with the decimal number [value] is written as; see [Rational.of]. */
    infix fun le(value: Float): BoolExpr = le(Rational.of(value))

    /** Like the `Long` overload, for an arbitrary-precision integer constant. */
    infix fun le(value: BigInteger): BoolExpr = le(Rational.of(value))

    /** Like the `Double` overload, for an exact decimal constant. */
    infix fun le(value: BigDecimal): BoolExpr = le(Rational.of(value))

    /** Creates an exact real non-strict ordering with the real value of an integer expression. */
    infix fun le(other: IntExpr): BoolExpr = le(other.asRealExpr())

    /** Creates a symbolic reversed real strict ordering. */
    infix fun gt(other: RealExpr): BoolExpr = RealLessThan(other, this)

    /** Creates a symbolic reversed real strict ordering with an exact constant. */
    infix fun gt(value: Rational): BoolExpr = gt(RealLiteral(value))

    /** Creates a symbolic reversed real strict ordering with an exact machine-integer constant. */
    infix fun gt(value: Long): BoolExpr = gt(Rational.of(value))

    /** Creates a symbolic reversed real strict ordering with an exact machine-integer constant. */
    infix fun gt(value: Int): BoolExpr = gt(value.toLong())

    /** Creates an exact real strict reverse ordering with the decimal number [value] is written as; see [Rational.of]. */
    infix fun gt(value: Double): BoolExpr = gt(Rational.of(value))

    /** Creates an exact real strict reverse ordering with the decimal number [value] is written as; see [Rational.of]. */
    infix fun gt(value: Float): BoolExpr = gt(Rational.of(value))

    /** Like the `Long` overload, for an arbitrary-precision integer constant. */
    infix fun gt(value: BigInteger): BoolExpr = gt(Rational.of(value))

    /** Like the `Double` overload, for an exact decimal constant. */
    infix fun gt(value: BigDecimal): BoolExpr = gt(Rational.of(value))

    /** Creates an exact real strict reverse ordering with the real value of an integer expression. */
    infix fun gt(other: IntExpr): BoolExpr = gt(other.asRealExpr())

    /** Creates a symbolic reversed real non-strict ordering. */
    infix fun ge(other: RealExpr): BoolExpr = RealLessOrEqual(other, this)

    /** Creates a symbolic reversed real non-strict ordering with an exact constant. */
    infix fun ge(value: Rational): BoolExpr = ge(RealLiteral(value))

    /** Creates a symbolic reversed real non-strict ordering with an exact machine-integer constant. */
    infix fun ge(value: Long): BoolExpr = ge(Rational.of(value))

    /** Creates a symbolic reversed real non-strict ordering with an exact machine-integer constant. */
    infix fun ge(value: Int): BoolExpr = ge(value.toLong())

    /** Creates an exact real non-strict reverse ordering with the decimal number [value] is written as; see [Rational.of]. */
    infix fun ge(value: Double): BoolExpr = ge(Rational.of(value))

    /** Creates an exact real non-strict reverse ordering with the decimal number [value] is written as; see [Rational.of]. */
    infix fun ge(value: Float): BoolExpr = ge(Rational.of(value))

    /** Like the `Long` overload, for an arbitrary-precision integer constant. */
    infix fun ge(value: BigInteger): BoolExpr = ge(Rational.of(value))

    /** Like the `Double` overload, for an exact decimal constant. */
    infix fun ge(value: BigDecimal): BoolExpr = ge(Rational.of(value))

    /** Creates an exact real non-strict reverse ordering with the real value of an integer expression. */
    infix fun ge(other: IntExpr): BoolExpr = ge(other.asRealExpr())

    /** Creates an exact real product; with variables on both sides it is quadratic, not linear. */
    operator fun times(other: RealExpr): RealExpr = RealProduct(this, other)

    /** Creates an exact real product with the real value of an integer expression. */
    operator fun times(other: IntExpr): RealExpr = times(other.asRealExpr())

    /** Creates the exact square of this expression. */
    fun square(): RealExpr = times(this)

    /** Scales by an exact constant. */
    operator fun times(value: Rational): RealExpr = RealScale(value, this)

    /** Scales by an exact machine-integer constant. */
    operator fun times(value: Long): RealExpr = times(Rational.of(value))

    /** Scales by an exact machine-integer constant. */
    operator fun times(value: Int): RealExpr = times(value.toLong())

    /** Creates an exact real scaling with the decimal number [value] is written as; see [Rational.of]. */
    operator fun times(value: Double): RealExpr = times(Rational.of(value))

    /** Creates an exact real scaling with the decimal number [value] is written as; see [Rational.of]. */
    operator fun times(value: Float): RealExpr = times(Rational.of(value))

    /** Like the `Long` overload, for an arbitrary-precision integer constant. */
    operator fun times(value: BigInteger): RealExpr = times(Rational.of(value))

    /** Like the `Double` overload, for an exact decimal constant. */
    operator fun times(value: BigDecimal): RealExpr = times(Rational.of(value))

    /** Creates an exact real negation. */
    operator fun unaryMinus(): RealExpr = RealNegation(this)

    /** Creates an exact real negation; the same as [unaryMinus], named for Java. */
    fun negate(): RealExpr = unaryMinus()
}
