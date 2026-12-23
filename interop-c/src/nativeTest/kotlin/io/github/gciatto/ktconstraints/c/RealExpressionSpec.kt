package io.github.gciatto.ktconstraints.c

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.evaluation.GroundEvaluator
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.gciatto.kt.math.BigInteger

/** Verifies exact arithmetic behind the exported C expression handles. */
class RealExpressionSpec :
    FunSpec({
        test("c/products-and-squares-preserve-variables") {
            val builder = ModelBuilder()
            val x = requireNotNull(builder.realVar("x"))
            val y = requireNotNull(builder.realVar("y"))
            val product: RealExpression = x.times(y)
            product.expr.variables shouldBe (x.expr.variables + y.expr.variables)
            x.square().expr shouldBe x.times(x).expr
        }

        test("c/products-squares-and-mixed-arithmetic-evaluate-exactly") {
            val x = requireNotNull(realConstant("-1/3"))
            val y = requireNotNull(realConstant("2/5"))
            GroundEvaluator.evaluate(x.times(y).expr) shouldBe Rational.of(-2, 15)
            GroundEvaluator.evaluate(x.square().expr) shouldBe Rational.of(1, 9)
            GroundEvaluator.evaluate(constant(3).square().expr) shouldBe BigInteger.of(9)
            GroundEvaluator.evaluate(constant(3).toReal().times(y).expr) shouldBe Rational.of(6, 5)
        }
    })
