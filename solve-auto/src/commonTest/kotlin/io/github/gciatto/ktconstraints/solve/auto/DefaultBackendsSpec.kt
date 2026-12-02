package io.github.gciatto.ktconstraints.solve.auto

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.bool.BoolToInt
import io.github.gciatto.ktconstraints.core.bool.BoolVar
import io.github.gciatto.ktconstraints.core.integer.IntToReal
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntProduct
import io.github.gciatto.ktconstraints.core.real.RealVar
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.spi.exception.UnsupportedModelException
import io.github.gciatto.ktconstraints.solve.spi.withSolver
import io.github.gciatto.ktconstraints.test.solve.benchmark.QuadraticCatalogue
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Every platform registers the pure-Kotlin route, and an exact route for real objectives. */
class DefaultBackendsSpec :
    FunSpec({
        test("defaults/kotlin-is-registered-on-every-platform") {
            AutoBackend.load().use { auto ->
                auto.registry
                    .require("kotlin/direct")
                    .descriptor.id shouldBe "kotlin/direct"
            }
        }

        test("defaults/real-objectives-reach-an-exact-route") {
            val model =
                ConstraintModel.of {
                    val x = realVar("x")
                    add(x le Rational.of(1, 2))
                    maximize(x)
                }
            val result = AutoBackend.load().use { auto -> auto.withSolver { it.solve(model) } }
            result.status shouldBe SolveStatus.OPTIMAL
            result.realObjectiveValue shouldBe Rational.of(1, 2)
        }

        test("defaults/quadratic-real-objectives-are-diagnosed-before-any-route-runs") {
            val model =
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    add(x ge 1)
                    add(y le 0)
                    maximize(x * y)
                }
            val failure = AutoBackend.load().use { auto -> shouldThrow<UnsupportedModelException> { auto.withSolver { it.solve(model) } } }
            val reasons = failure.report.unsupported
            reasons.first() shouldBe "model: QUADRATIC_PROGRAM"
            reasons.any { "NONCONVEX_QP, which no registered backend offers" in it && "quadratic" in it } shouldBe true
            reasons.filter { "rejected" in it }.filterNot { "Missing capability: NONCONVEX_QP" in it } shouldBe emptyList()
        }

        test("defaults/convex-quadratic-programs-are-solved-exactly-without-a-tolerance") {
            val model =
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    add((x + y) le 4)
                    minimize((x - 3).square() + (y - 2).square())
                }
            val result = AutoBackend.load().use { auto -> auto.withSolver { it.solve(model) } }
            result.status shouldBe SolveStatus.OPTIMAL
            result.realObjectiveValue shouldBe Rational.of(1, 2)
            result.descriptor.id shouldBe "kotlin/direct"
        }

        test("defaults/coupled-MIQP-is-solved-exactly-without-a-tolerance") {
            val instance = QuadraticCatalogue.integerLots(3, 1)
            val result = AutoBackend.load().use { auto -> auto.withSolver { it.solve(instance.model) } }
            result.status shouldBe SolveStatus.OPTIMAL
            result.realObjectiveValue shouldBe instance.expectedRealObjective
            result.descriptor.id shouldBe "kotlin/direct"
        }

        test("defaults/linearizable-quadratic-objectives-are-solved-exactly") {
            val model =
                ConstraintModel.of {
                    val x = intVar("x", 0..3)
                    val r = realVar("r")
                    add(r le 1)
                    maximize(IntToReal(IntProduct(x, x)) + r)
                }
            val result = AutoBackend.load().use { auto -> auto.withSolver { it.solve(model) } }
            result.status shouldBe SolveStatus.OPTIMAL
            result.realObjectiveValue shouldBe Rational.of(10)
            result.metadata.messages.any { "linearized" in it } shouldBe true
        }

        test("defaults/binary-times-bounded-real-is-solved-exactly") {
            lateinit var x: RealVar
            lateinit var b: BoolVar
            val model =
                ConstraintModel.of {
                    x = realVar("x")
                    b = boolVar("b")
                    add(x ge 0)
                    add(x le Rational.of(5, 2))
                    maximize(x * BoolToInt(b) - BoolToInt(b) * 2 + x * Rational.of(-1, 10))
                }
            val result = AutoBackend.load().use { auto -> auto.withSolver { it.solve(model) } }
            result.status shouldBe SolveStatus.OPTIMAL
            result.realObjectiveValue shouldBe Rational.of(1, 4)
            val assignment = checkNotNull(result.assignment)
            assignment.valueOf(x) shouldBe Rational.of(5, 2)
            assignment.valueOf(b) shouldBe true
        }
    })
