package io.github.gciatto.ktconstraints.solve.spi.algebra

import io.github.gciatto.ktconstraints.core.Rational
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Exact polynomial arithmetic of degree at most two. */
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
    })
