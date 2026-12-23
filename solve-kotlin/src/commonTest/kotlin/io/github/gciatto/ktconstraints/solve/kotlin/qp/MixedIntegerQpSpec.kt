package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.integer.IntToReal
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.kotlin.lp.BranchAndBound
import io.github.gciatto.ktconstraints.solve.kotlin.lp.DeltaRational
import io.github.gciatto.ktconstraints.solve.kotlin.lp.SimplexStopped
import io.github.gciatto.ktconstraints.solve.linear.LinearSolution
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.random.Random

/** Exact mixed-integer search, including comparison with independently enumerated continuous subproblems. */
class MixedIntegerQpSpec :
    FunSpec({
        /** Runs the common search over exact QP nodes. */
        fun search(model: ConstraintModel): BranchAndBound = BranchAndBound(QuadraticRelaxation(QuadraticProgram.of(model)))

        test("miqp/rounded-square-uses-the-quadratic-objective") {
            val model =
                ConstraintModel.of {
                    val x = IntToReal(intVar("x", 0..5))
                    minimize((x - Rational.of(12, 5)).square())
                }
            val result = search(model).maximize().shouldBeInstanceOf<BranchAndBound.Outcome.Optimal>()
            result.incumbent.values shouldBe listOf(Rational.of(2))
            result.incumbent.score shouldBe DeltaRational.of(-Rational.of(4, 25))
        }

        test("miqp/coupled-integers-and-continuous-column") {
            val model =
                ConstraintModel.of {
                    val x = IntToReal(intVar("x", 0..3))
                    val y = IntToReal(intVar("y", 0..3))
                    val z = realVar("z")
                    add((x + y + z) eq Rational.of(5, 2))
                    add(z ge 0)
                    minimize((x - Rational.of(6, 5)).square() + (y - Rational.of(6, 5)).square() + z.square())
                }
            val result = search(model).maximize().shouldBeInstanceOf<BranchAndBound.Outcome.Optimal>()
            result.incumbent.score shouldBe DeltaRational.of(-Rational.of(33, 100))
            LinearSolution(QuadraticProgram.of(model).linear, result.incumbent.values).isFeasible shouldBe true
        }

        test("miqp/feasible-relaxation-without-an-integer-point") {
            val model =
                ConstraintModel.of {
                    val x = IntToReal(intVar("x", 0..2))
                    add(x eq Rational.of(1, 2))
                    minimize(x.square())
                }
            search(model).maximize() shouldBe BranchAndBound.Outcome.Infeasible
        }

        test("miqp/unboundedness-needs-an-integer-feasible-point") {
            for (infeasible in listOf(false, true)) {
                val model =
                    ConstraintModel.of {
                        val x = IntToReal(intVar("x", 0..2))
                        val y = realVar("y")
                        if (infeasible) add(x eq Rational.of(1, 2)) else add(x ge Rational.of(1, 2))
                        minimize(x.square() - y)
                    }
                search(model).maximize() shouldBe if (infeasible) BranchAndBound.Outcome.Infeasible else BranchAndBound.Outcome.Unbounded
            }
        }

        test("miqp/unknown-relaxation-interrupts-instead-of-proving-an-optimum") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = IntToReal(intVar("x", 0..5))
                        minimize((x - Rational.of(12, 5)).square())
                    },
                )
            val search = BranchAndBound(QuadraticRelaxation(program, iterationBudget = 0))
            shouldThrow<SimplexStopped> { search.maximize() }
            search.incumbent shouldBe null
            search.bestBound() shouldBe null
        }

        test("miqp/seeded-convex-programs-match-enumerated-continuous-subproblems") {
            val random = Random(87123)
            repeat(16) {
                val a = Rational.of(random.nextLong(-3, 10), 3)
                val b = Rational.of(random.nextLong(-3, 10), 4)
                val c = Rational.of(random.nextLong(1, 9), 2)

                /** Rebuilds independent scopes for search and each fixed-integer oracle problem. */
                fun model(
                    fixedX: Int? = null,
                    fixedY: Int? = null,
                ): ConstraintModel =
                    ConstraintModel.of {
                        val x = if (fixedX == null) IntToReal(intVar("x", 0..3)) else realVar("x")
                        val y = if (fixedY == null) IntToReal(intVar("y", 0..3)) else realVar("y")
                        val z = realVar("z")
                        if (fixedX != null) add(x eq fixedX)
                        if (fixedY != null) add(y eq fixedY)
                        add(z ge 0)
                        add((x + y + z) ge c)
                        minimize((x - a).square() + (y - b).square() * 2 + (z - x + y).square())
                    }
                val oracle =
                    (0..3)
                        .flatMap { x ->
                            (0..3).map { y ->
                                ActiveSetQpSolver(QuadraticProgram.of(model(x, y))).solve().shouldBeInstanceOf<QpResult.Optimal>().objective
                            }
                        }.min()
                val result = search(model()).maximize().shouldBeInstanceOf<BranchAndBound.Outcome.Optimal>()
                result.incumbent.score shouldBe DeltaRational.of(-oracle)
            }
        }
    })
