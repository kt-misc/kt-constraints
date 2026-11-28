package io.github.gciatto.ktconstraints.solve.linear

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.real.RealLiteral
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith

/** Exact polynomial arithmetic of degree at most two, and the normalization of model expressions through it. */
class PolynomialSpec :
    FunSpec({
        fun variable(index: Int) = Polynomial.of(Affine.of(index))

        fun constant(value: Long) = Polynomial.of(Affine.of(Rational.of(value)))

        infix fun Polynomial.mul(other: Polynomial): Polynomial = requireNotNull(this * other)

        test("polynomial/monomials-are-canonical-and-aggregated") {
            val x = variable(0)
            val y = variable(1)
            val product = (x mul y) * Rational.of(2) + (y mul x) * Rational.of(3)
            product.quadratic shouldBe mapOf((0 to 1) to Rational.of(5))
        }

        test("polynomial/cancelling-terms-disappear") {
            val x = variable(0)
            val y = variable(1)
            val reduced = ((x + y) mul (x + y)) - (x mul x) - (x mul y) * Rational.of(2)
            reduced.quadratic shouldBe mapOf((1 to 1) to Rational.ONE)
            reduced.linear shouldBe Affine.ZERO
            val difference = (x - constant(2)) mul (x + constant(2))
            difference.quadratic shouldBe mapOf((0 to 0) to Rational.ONE)
            difference.linear shouldBe Affine.of(Rational.of(-4))
        }

        test("polynomial/degree-above-two-is-refused") {
            val x = variable(0)
            val square = x mul x
            (square * x) shouldBe null
            (constant(3) mul square).quadratic shouldBe mapOf((0 to 0) to Rational.of(3))
        }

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
