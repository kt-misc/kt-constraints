package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.gciatto.kt.math.BigInteger
import kotlin.random.Random

/** Floating proposals become answers only through exact reconstruction and independent certificates. */
class VerifiedQpSolverSpec :
    FunSpec({
        test("correct working set reconstructs exactly and wrong or perturbed rows fall back") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        add(x ge 1)
                        add(x le 3)
                        minimize(x.square())
                    },
                )
            val problem = QuadraticProblem(program)
            val expected = ActiveSetQpSolver(program).solve().shouldBeInstanceOf<QpResult.Optimal>()
            VerifiedQpSolver.reconstruct(program, problem, listOf(0)) shouldBe expected
            for (guess in listOf(emptyList(), listOf(1), listOf(-1), listOf(2), listOf(0, 0))) {
                VerifiedQpSolver.reconstruct(program, problem, guess) shouldBe null
                val result = VerifiedQpSolver.solve(program, guess = guess).shouldBeInstanceOf<QpResult.Optimal>()
                result.objective shouldBe expected.objective
            }
            val changed = QuadraticProblem(program, mapOf(0 to (null to Rational.ZERO)))
            VerifiedQpSolver.reconstruct(program, changed, listOf(0)) shouldBe null
            val result = VerifiedQpSolver.solve(program, problem = changed).shouldBeInstanceOf<QpResult.Infeasible>()
            QuadraticCertificates.infeasible(program, result.lambda, result.mu, changed) shouldBe true
        }

        test("ill conditioned and dependent systems preserve exact evidence") {
            for (weight in listOf(Rational.ZERO, Rational.of(1, 1_000_000_000_000), Rational.of(1_000_000_000_000))) {
                val program =
                    QuadraticProgram.of(
                        ConstraintModel.of {
                            val x = realVar("x")
                            val y = realVar("y")
                            add((x + y) eq 1)
                            add((x * 2 + y * 2) eq 2)
                            add(x ge 0)
                            add(y ge 0)
                            minimize((x - Rational.of(1, 3)).square() + y.square() * weight)
                        },
                    )
                val exact = ActiveSetQpSolver(program).solve().shouldBeInstanceOf<QpResult.Optimal>()
                val result = VerifiedQpSolver.solve(program).shouldBeInstanceOf<QpResult.Optimal>()
                result.objective shouldBe exact.objective
                QuadraticCertificates.optimal(program, result.x, result.certificate.lambda, result.certificate.mu) shouldBe true
            }
        }

        test("coefficients outside Double range fall back without losing exact semantics") {
            val huge = BigInteger.TEN.pow(400)
            for (scale in listOf(Rational.of(huge), Rational.of(BigInteger.ONE, huge))) {
                val program =
                    QuadraticProgram.of(
                        ConstraintModel.of {
                            val x = realVar("x")
                            add(x ge 0)
                            minimize((x - Rational.of(1, 3)).square() * scale)
                        },
                    )
                val expected = ActiveSetQpSolver(program).solve().shouldBeInstanceOf<QpResult.Optimal>()
                val result = VerifiedQpSolver.solve(program).shouldBeInstanceOf<QpResult.Optimal>()
                result.objective shouldBe expected.objective
                QuadraticCertificates.optimal(program, result.x, result.certificate.lambda, result.certificate.mu) shouldBe true
            }
        }

        test("seeded dense convex programs match pure exact solving") {
            val random = Random(29071)
            repeat(40) {
                val program =
                    QuadraticProgram.of(
                        ConstraintModel.of {
                            val x = realVar("x")
                            val y = realVar("y")
                            val z = realVar("z")
                            val xs = listOf(x, y, z)
                            xs.forEach {
                                add(it ge 0)
                                add(it le 4)
                            }
                            add((x + y + z) ge Rational.of(random.nextLong(1, 20), 4))
                            minimize(
                                xs.map { (it - Rational.of(random.nextLong(-5, 15), 3)).square() }.reduce { a, b -> a + b } +
                                    (x + y * 2 - z).square(),
                            )
                        },
                    )
                val exact = ActiveSetQpSolver(program).solve().shouldBeInstanceOf<QpResult.Optimal>()
                val result = VerifiedQpSolver.solve(program).shouldBeInstanceOf<QpResult.Optimal>()
                result.objective shouldBe exact.objective
                QuadraticCertificates.optimal(program, result.x, result.certificate.lambda, result.certificate.mu) shouldBe true
            }
        }

        test("unbounded and singular linear directions use exact rays") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        val y = realVar("y")
                        minimize(x.square() - y)
                    },
                )
            val result = VerifiedQpSolver.solve(program).shouldBeInstanceOf<QpResult.Unbounded>()
            QuadraticCertificates.unbounded(program, result.x, result.r) shouldBe true
        }

        test("floating solver proposes a reconstructible optimum on a coupled constrained problem") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        val y = realVar("y")
                        add(x ge 0)
                        add(y ge 0)
                        add((x + y) ge 3)
                        minimize(x.square() + (y - 1).square())
                    },
                )
            val problem = QuadraticProblem(program)
            val guess = requireNotNull(FloatingActiveSetQpSolver(problem).activeSet())
            val result = VerifiedQpSolver.reconstruct(program, problem, guess).shouldBeInstanceOf<QpResult.Optimal>()
            result.objective shouldBe Rational.of(2)
        }
    })
