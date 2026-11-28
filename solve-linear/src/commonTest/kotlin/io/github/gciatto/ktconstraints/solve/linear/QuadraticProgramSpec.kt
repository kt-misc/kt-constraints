package io.github.gciatto.ktconstraints.solve.linear

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.spi.exception.UnsupportedModelException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith

/** Quadratic objectives over linear constraints, in the canonical form `½·xᵀQx + cᵀx + d`. */
class QuadraticProgramSpec :
    FunSpec({
        fun example() =
            ConstraintModel.of {
                val x = realVar("x")
                val y = realVar("y")
                add((x + y) le 10)
                minimize(x.square() * 3 + (x * y) * 4 + y.square() * 5 + x * 2 + 7)
            }

        test("quadratic-program/hessian-doubles-squares-only") {
            val objective = requireNotNull(QuadraticProgram.of(example()).objective)
            objective.hessian shouldBe mapOf((0 to 0) to Rational.of(6), (0 to 1) to Rational.of(4), (1 to 1) to Rational.of(10))
            objective.terms shouldBe mapOf(0 to Rational.of(2))
            objective.constant shouldBe Rational.of(7)
            objective.maximize shouldBe false
            objective.real shouldBe true
        }

        test("quadratic-program/objective-evaluates-as-the-model-expression") {
            val objective = requireNotNull(QuadraticProgram.of(example()).objective)
            objective.evaluate(listOf(Rational.ONE, Rational.of(2))) shouldBe Rational.of(40)
            objective.evaluate(listOf(Rational.of(-1, 2), Rational.of(1, 3))) shouldBe Rational.of(239, 36)
        }

        test("quadratic-program/keeps-linear-rows-and-columns") {
            val program = QuadraticProgram.of(example())
            program.columns.map { it.variable.name } shouldBe listOf("x", "y")
            program.rows shouldBe
                listOf(LinearRow(mapOf(0 to Rational.ONE, 1 to Rational.ONE), LinearRelation.LESS_OR_EQUAL, Rational.of(10)))
            program.hasIntegers shouldBe false
            program.hasStrictRows shouldBe false
        }

        test("quadratic-program/linear-programs-still-refuse-quadratic-objectives") {
            LinearProgram.report(example()).unsupported.single() shouldStartWith "Product of variables"
            shouldThrow<UnsupportedModelException> { LinearProgram.of(example()) }
        }

        test("quadratic-program/quadratic-constraints-are-reported") {
            val model =
                ConstraintModel.of {
                    val x = realVar("x")
                    val z = intVar("z", 0..3)
                    add(x.square() le 4)
                    maximize(z * x)
                }
            QuadraticProgram.report(model).unsupported.single() shouldStartWith "Product of variables"
            shouldThrow<UnsupportedModelException> { QuadraticProgram.of(model) }
        }

        test("quadratic-program/integer-objectives-and-maximization-are-kept") {
            val model =
                ConstraintModel.of {
                    val z = intVar("z", 0..3)
                    maximize(z * z - z)
                }
            val program = QuadraticProgram.of(model)
            program.hasIntegers shouldBe true
            val objective = requireNotNull(program.objective)
            objective.hessian shouldBe mapOf((0 to 0) to Rational.of(2))
            objective.terms shouldBe mapOf(0 to Rational.of(-1))
            objective.maximize shouldBe true
            objective.real shouldBe false
        }
    })
