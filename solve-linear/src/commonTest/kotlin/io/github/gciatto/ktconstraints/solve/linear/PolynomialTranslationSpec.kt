package io.github.gciatto.ktconstraints.solve.linear

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.real.RealLiteral
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith

/** Model expressions are normalized into polynomials before translation. */
class PolynomialTranslationSpec :
    FunSpec({
        test("polynomial/constraints-that-cancel-to-linear-are-linear") {
            val model =
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    add(((x + y).square() - x.square() - (x * y) * 2 - y.square() + x) le 1)
                    add(((x - 2) * (x + 2) - x.square()) le y)
                }
            val program = LinearProgram.of(model)
            program.rows.map { it.terms to it.rhs } shouldBe
                listOf(
                    mapOf(0 to Rational.ONE) to Rational.ONE,
                    mapOf(1 to Rational.of(-1)) to Rational.of(4),
                )
        }

        test("polynomial/cubic-expressions-are-reported") {
            val model =
                ConstraintModel.of {
                    val x = realVar("x")
                    add((x.square() * x) le RealLiteral(Rational.ONE))
                }
            LinearProgram.report(model).unsupported.single() shouldStartWith "Polynomial of degree above two"
        }
    })
