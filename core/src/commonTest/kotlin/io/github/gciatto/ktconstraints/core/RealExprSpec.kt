package io.github.gciatto.ktconstraints.core

import io.github.gciatto.ktconstraints.core.bool.BoolVar
import io.github.gciatto.ktconstraints.core.domain.IntDomain
import io.github.gciatto.ktconstraints.core.evaluation.GroundEvaluator
import io.github.gciatto.ktconstraints.core.evaluation.Valuation
import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.core.integer.IntToReal
import io.github.gciatto.ktconstraints.core.integer.IntVar
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntProduct
import io.github.gciatto.ktconstraints.core.real.RealLiteral
import io.github.gciatto.ktconstraints.core.real.RealVar
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealDifference
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealNegation
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealProduct
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealScale
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealSum
import io.github.gciatto.ktconstraints.core.real.relation.RealEquality
import io.github.gciatto.ktconstraints.core.real.relation.RealLessOrEqual
import io.github.gciatto.ktconstraints.core.real.relation.RealLessThan
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.gciatto.kt.math.BigDecimal
import org.gciatto.kt.math.BigInteger

/** Real expressions are typed, ground-evaluated exactly, and bound through valuations. */
class RealExprSpec :
    FunSpec({
        test("real/nodes-are-typed-and-expose-operands") {
            val x = VariableFactory.empty().realVar("x")
            x.sort shouldBe Sort.Real
            RealLiteral(Rational.of(1, 2)).sort shouldBe Sort.Real
            IntToReal(IntLiteral(3)).sort shouldBe Sort.Real
            RealScale(Rational.of(2), x).children shouldBe listOf(x)
            RealLessThan(x, RealLiteral(Rational.ONE)).sort shouldBe Sort.Bool
            RealSum(x, x).variables shouldBe setOf(x)
        }

        test("real/integer-and-real-expressions-mix-through-their-real-value") {
            val factory = VariableFactory.empty()
            val x = factory.intVar("x", IntDomain.of(0, 10))
            val y = factory.realVar("y")
            x + y shouldBe RealSum(IntToReal(x), y)
            y + x shouldBe RealSum(y, IntToReal(x))
            x - y shouldBe RealDifference(IntToReal(x), y)
            y - x shouldBe RealDifference(y, IntToReal(x))
            (x le y) shouldBe RealLessOrEqual(IntToReal(x), y)
            (y ge x) shouldBe RealLessOrEqual(IntToReal(x), y)
            (x lt y) shouldBe RealLessThan(IntToReal(x), y)
            (y gt x) shouldBe RealLessThan(IntToReal(x), y)
            (x eq y) shouldBe RealEquality(IntToReal(x), y)
            (y eq x) shouldBe RealEquality(y, IntToReal(x))
        }

        test("real/double-and-float-literals-are-the-decimals-written") {
            val y = VariableFactory.empty().realVar("y")
            (y le 4.5) shouldBe RealLessOrEqual(y, RealLiteral(Rational.of(9, 2)))
            (y ge 0.1f) shouldBe RealLessOrEqual(RealLiteral(Rational.of(1, 10)), y)
            y * 0.5 shouldBe RealScale(Rational.of(1, 2), y)
            y * 1.5f shouldBe RealScale(Rational.of(3, 2), y)
            y + 0.1 shouldBe RealSum(y, RealLiteral(Rational.of(1, 10)))
            y - 0.25f shouldBe RealDifference(y, RealLiteral(Rational.of(1, 4)))
            (y eq 2.0) shouldBe RealEquality(y, RealLiteral(Rational.of(2)))
            shouldThrow<IllegalArgumentException> { y le Double.NaN }
        }

        test("real/big-integer-and-big-decimal-constants-are-exact") {
            val y = VariableFactory.empty().realVar("y")
            val huge = BigInteger.of("100000000000000000000")
            (y le huge) shouldBe RealLessOrEqual(y, RealLiteral(Rational.of(huge)))
            y * BigDecimal.of("0.5") shouldBe RealScale(Rational.of(1, 2), y)
            y + BigDecimal.of("0.1") shouldBe RealSum(y, RealLiteral(Rational.of(1, 10)))
            (y gt BigDecimal.of("2.25")) shouldBe RealLessThan(RealLiteral(Rational.of(9, 4)), y)
        }

        test("real/ground-evaluation-is-exact") {
            GroundEvaluator.evaluate(RealSum(RealLiteral(Rational.of(1, 3)), RealLiteral(Rational.of(1, 6)))) shouldBe Rational.of(1, 2)
            GroundEvaluator.evaluate(RealScale(Rational.of(2, 3), RealLiteral(Rational.of(3)))) shouldBe Rational.of(2)
            GroundEvaluator.evaluate(RealDifference(RealLiteral(Rational.ZERO), RealLiteral(Rational.of(1, 7)))) shouldBe Rational.of(-1, 7)
            GroundEvaluator.evaluate(RealNegation(RealLiteral(Rational.of(5, 2)))) shouldBe Rational.of(-5, 2)
            GroundEvaluator.evaluate(IntToReal(IntLiteral("100000000000000000000"))) shouldBe
                Rational.of(BigInteger.of("100000000000000000000"))
        }

        test("real/order-and-equality-are-exact") {
            val third = RealLiteral(Rational.of(1, 3))
            val half = RealLiteral(Rational.of(1, 2))
            GroundEvaluator.evaluate(RealLessThan(third, half)) shouldBe true
            GroundEvaluator.evaluate(RealLessThan(half, half)) shouldBe false
            GroundEvaluator.evaluate(RealLessOrEqual(half, half)) shouldBe true
            GroundEvaluator.evaluate(RealEquality(RealSum(third, third), RealScale(Rational.of(2), third))) shouldBe true
        }

        test("real/valuations-bind-real-variables") {
            val x = VariableFactory.empty().realVar("x")
            val bound =
                object : Valuation {
                    override fun valueOf(variable: BoolVar): Boolean? = null

                    override fun valueOf(variable: IntVar): BigInteger? = null

                    override fun valueOf(variable: RealVar): Rational? = Rational.of(-3, 4)
                }
            GroundEvaluator.evaluate(RealScale(Rational.of(4), x), bound) shouldBe Rational.of(-3)
            val unbound =
                object : Valuation {
                    override fun valueOf(variable: BoolVar): Boolean? = null

                    override fun valueOf(variable: IntVar): BigInteger? = null
                }
            shouldThrow<IllegalArgumentException> { GroundEvaluator.evaluate(x, unbound) }
            shouldThrow<IllegalArgumentException> { GroundEvaluator.evaluate(RealSum(x, x)) }
        }

        test("real/products-are-symbolic-and-exact") {
            val factory = VariableFactory.empty()
            val x = factory.realVar("x")
            val y = factory.realVar("y")
            x * y shouldBe RealProduct(x, y)
            x.square() shouldBe RealProduct(x, x)
            RealProduct(x, y).children shouldBe listOf(x, y)
            RealProduct(x, RealSum(y, x)).variables shouldBe setOf(x, y)
            val half = RealLiteral(Rational.of(1, 2))
            val negativeTwoThirds = RealLiteral(Rational.of(-2, 3))
            GroundEvaluator.evaluate(RealProduct(half, negativeTwoThirds)) shouldBe Rational.of(-1, 3)
            GroundEvaluator.evaluate((half - 3).square()) shouldBe Rational.of(25, 4)
        }

        test("real/products-mix-integer-and-real-operands") {
            val factory = VariableFactory.empty()
            val i = factory.intVar("i", IntDomain.of(0, 10))
            val y = factory.realVar("y")
            i * y shouldBe RealProduct(IntToReal(i), y)
            y * i shouldBe RealProduct(y, IntToReal(i))
            i.square() shouldBe IntProduct(i, i)
            GroundEvaluator.evaluate(IntToReal(IntLiteral(3)) * RealLiteral(Rational.of(1, 6))) shouldBe Rational.of(1, 2)
        }

        test("real/products-bind-through-valuations") {
            val x = VariableFactory.empty().realVar("x")
            val bound =
                object : Valuation {
                    override fun valueOf(variable: BoolVar): Boolean? = null

                    override fun valueOf(variable: IntVar): BigInteger? = null

                    override fun valueOf(variable: RealVar): Rational? = Rational.of(-3, 4)
                }
            GroundEvaluator.evaluate((x - 3).square() + x * 2, bound) shouldBe Rational.of(201, 16)
        }
    })
