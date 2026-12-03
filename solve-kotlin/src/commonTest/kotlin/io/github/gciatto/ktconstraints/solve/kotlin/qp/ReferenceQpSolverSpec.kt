package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class ReferenceQpSolverSpec :
    FunSpec({
        suspend fun optimal(
            model: ConstraintModel,
            value: Rational,
            point: List<Rational>? = null,
        ) {
            val program = QuadraticProgram.of(model)
            val result = ReferenceQpSolver.solve(program).shouldBeInstanceOf<QpResult.Optimal>()
            result.objective shouldBe value
            if (point != null) result.x shouldBe point
            QuadraticCertificates.optimal(program, result.x, result.certificate.lambda, result.certificate.mu) shouldBe true
        }

        test("reference-qp/unconstrained-translated-square") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    minimize((x - 3).square())
                },
                Rational.ZERO,
                listOf(Rational.of(3)),
            )
        }
        test("reference-qp/active-lower-inequality") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    add(x ge 2)
                    minimize(x.square())
                },
                Rational.of(4),
                listOf(Rational.of(2)),
            )
        }
        test("reference-qp/equality-constrained-rational-optimum") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    add((x + y) eq 1)
                    minimize(x.square() + y.square())
                },
                Rational.of(1, 2),
                listOf(Rational.of(1, 2), Rational.of(1, 2)),
            )
        }
        test("reference-qp/singular-hessian-with-multiple-optima") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    minimize((x + y - 1).square())
                },
                Rational.ZERO,
            )
        }
        test("reference-qp/singular-hessian-with-a-bounded-feasible-region") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    add(x ge 2)
                    add(y ge 3)
                    add(y le 4)
                    minimize(x.square())
                },
                Rational.of(4),
            )
        }
        test("reference-qp/redundant-active-constraints") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    add(x ge 2)
                    add((x * 2) ge 4)
                    add(x eq 2)
                    minimize(x.square())
                },
                Rational.of(4),
            )
        }
        test("reference-qp/three-variable-rational-kkt-point") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    val z = realVar("z")
                    add((x + y + z) eq 1)
                    add(z ge 0)
                    minimize(x.square() + y.square() * 2 + z.square() * 3)
                },
                Rational.of(6, 11),
                listOf(Rational.of(6, 11), Rational.of(3, 11), Rational.of(2, 11)),
            )
        }
        test("reference-qp/maximize-concave-objective-reports-the-original-value") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    maximize(-(x - 3).square() + 7)
                },
                Rational.of(7),
                listOf(Rational.of(3)),
            )
        }
        test("reference-qp/unbounded-singular-quadratic") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        val y = realVar("y")
                        minimize(x.square() - y * 2)
                    },
                )
            val result = ReferenceQpSolver.solve(program).shouldBeInstanceOf<QpResult.Unbounded>()
            QuadraticCertificates.unbounded(program, result.x, result.r) shouldBe true
        }
        test("reference-qp/contradictory-rows-return-verified-farkas-evidence") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        add(x ge 2)
                        add(x le 1)
                        minimize(x.square())
                    },
                )
            val result = ReferenceQpSolver.solve(program).shouldBeInstanceOf<QpResult.Infeasible>()
            QuadraticCertificates.infeasible(program, result.lambda, result.mu) shouldBe true
        }
        test("reference-qp/reject-nonconvex-integer-and-strict-programs") {
            val models =
                listOf(
                    ConstraintModel.of {
                        val x = realVar("x")
                        minimize(-x.square())
                    },
                    ConstraintModel.of {
                        val x = intVar("x", 0..2)
                        minimize(x.square())
                    },
                    ConstraintModel.of {
                        val x = realVar("x")
                        add(x lt 1)
                        minimize(x.square())
                    },
                )
            models.forEach { shouldThrow<IllegalArgumentException> { ReferenceQpSolver.solve(QuadraticProgram.of(it)) } }
        }
        test("reference-qp/oversized-active-set-search-returns-unknown") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        repeat(11) { add(x le it) }
                        minimize(x.square())
                    },
                )
            ReferenceQpSolver.solve(program) shouldBe QpResult.Unknown
        }
    })
