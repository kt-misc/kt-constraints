package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.real.RealExpr
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.random.Random

class ActiveSetQpSolverSpec :
    FunSpec({
        suspend fun optimal(
            model: ConstraintModel,
            value: Rational,
            point: List<Rational>? = null,
        ) {
            val program = QuadraticProgram.of(model)
            val result = ActiveSetQpSolver(program).solve().shouldBeInstanceOf<QpResult.Optimal>()
            result.objective shouldBe value
            if (point != null) result.x shouldBe point
            QuadraticCertificates.optimal(program, result.x, result.certificate.lambda, result.certificate.mu) shouldBe true
        }

        test("active-set-qp/zero-budget-returns-unknown") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        minimize((x - 1).square())
                    },
                )
            ActiveSetQpSolver(program).solve(iterationBudget = 0) shouldBe QpResult.Unknown
        }
        repeat(36) { seed ->
            test("active-set-qp/seeded-convex-differential/$seed") {
                val random = Random(seed)
                val n = random.nextInt(2, 5)
                val model =
                    ConstraintModel.of {
                        val xs = List(n) { realVar("x$it") }
                        val origin = List(n) { random.nextInt(-2, 3) }

                        fun expression(coefficients: List<Int>): RealExpr =
                            xs.indices.map { xs[it] * coefficients[it] }.reduce { a, b -> a + b }
                        // Rank-deficient B and duplicate tight rows exercise singularity and degeneracy.
                        val squares =
                            List(if (seed % 3 == 0) 1 else n) {
                                expression(List(n) { random.nextInt(-2, 3) }).square()
                            }
                        minimize(squares.reduce { a, b -> a + b } * Rational.of(1, 2) + expression(List(n) { random.nextInt(-3, 4) }))
                        val row = List(n) { random.nextInt(-2, 3) }
                        repeat(random.nextInt(1, 9)) { i ->
                            val a = if (seed % 2 == 0) row else List(n) { random.nextInt(-2, 3) }
                            val rhs = a.indices.sumOf { a[it] * origin[it] } + if (i < 2) 0 else random.nextInt(0, 4)
                            add(expression(a) le rhs)
                        }
                        if (seed % 4 == 0) {
                            val a = List(n) { random.nextInt(-2, 3) }
                            add(expression(a) eq a.indices.sumOf { a[it] * origin[it] })
                        }
                        add(xs[0] ge origin[0] - 2)
                        add(xs[0] le origin[0] + 2)
                    }
                val program = QuadraticProgram.of(model)
                val expected = ReferenceQpSolver.solve(program)
                val actual = ActiveSetQpSolver(program).solve()
                when (expected) {
                    is QpResult.Optimal -> {
                        actual.shouldBeInstanceOf<QpResult.Optimal>().objective shouldBe expected.objective
                        QuadraticCertificates.optimal(program, actual.x, actual.certificate.lambda, actual.certificate.mu) shouldBe true
                    }
                    is QpResult.Unbounded -> {
                        actual.shouldBeInstanceOf<QpResult.Unbounded>()
                        QuadraticCertificates.unbounded(program, actual.x, actual.r) shouldBe true
                    }
                    else -> error("Unexpected reference result for seed $seed: $expected")
                }
            }
        }
        test("active-set-qp/twelve-variables-thirty-rows") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val xs = List(12) { realVar("x$it") }
                        xs.forEach { add(it ge 1) }
                        xs.forEach { add(it le 5) }
                        repeat(6) { add((xs[it] + xs[it + 6]) ge 3) }
                        minimize(xs.map { it.square() }.reduce { a, b -> a + b })
                    },
                )
            val result = ActiveSetQpSolver(program).solve().shouldBeInstanceOf<QpResult.Optimal>()
            result.objective shouldBe Rational.of(27)
            QuadraticCertificates.optimal(program, result.x, result.certificate.lambda, result.certificate.mu) shouldBe true
        }
        test("active-set-qp/unconstrained-translated-square") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    minimize((x - 3).square())
                },
                Rational.ZERO,
                listOf(Rational.of(3)),
            )
        }
        test("active-set-qp/active-lower-inequality") {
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
        test("active-set-qp/equality-constrained-rational-optimum") {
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
        test("active-set-qp/singular-hessian-with-multiple-optima") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    minimize((x + y - 1).square())
                },
                Rational.ZERO,
            )
        }
        test("active-set-qp/singular-hessian-with-a-bounded-feasible-region") {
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
        test("active-set-qp/redundant-active-constraints") {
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
        test("active-set-qp/three-variable-rational-kkt-point") {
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
        test("active-set-qp/maximize-concave-objective-reports-the-original-value") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    maximize(-(x - 3).square() + 7)
                },
                Rational.of(7),
                listOf(Rational.of(3)),
            )
        }
        test("active-set-qp/null-curvature-descent-stops-at-a-blocker") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    add(y le 3)
                    minimize((x - 1).square() - y)
                },
                Rational.of(-3),
                listOf(Rational.ONE, Rational.of(3)),
            )
        }
        test("active-set-qp/drops-an-initially-active-inequality") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    add(x ge 0)
                    minimize((x - 2).square())
                },
                Rational.ZERO,
                listOf(Rational.of(2)),
            )
        }
        test("active-set-qp/degenerate-vertex-requires-a-zero-length-blocking-step") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    add(x ge 0)
                    add(y ge 0)
                    add((x + y) le 0)
                    minimize((x - 1).square() + (y - 2).square())
                },
                Rational.of(5),
                listOf(Rational.ZERO, Rational.ZERO),
            )
        }
        test("active-set-qp/dependent-equalities-retain-certificate-order") {
            optimal(
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    add((x + y) eq 1)
                    add((x * 2 + y * 2) eq 2)
                    add(x ge 0)
                    minimize(x.square() + y.square())
                },
                Rational.of(1, 2),
            )
        }
        test("active-set-qp/unbounded-singular-quadratic") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        val y = realVar("y")
                        minimize(x.square() - y * 2)
                    },
                )
            val result = ActiveSetQpSolver(program).solve().shouldBeInstanceOf<QpResult.Unbounded>()
            QuadraticCertificates.unbounded(program, result.x, result.r) shouldBe true
        }
        test("active-set-qp/contradictory-rows-return-verified-farkas-evidence") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        add(x ge 2)
                        add(x le 1)
                        minimize(x.square())
                    },
                )
            val result = ActiveSetQpSolver(program).solve().shouldBeInstanceOf<QpResult.Infeasible>()
            QuadraticCertificates.infeasible(program, result.lambda, result.mu) shouldBe true
        }
        test("active-set-qp/reject-nonconvex-integer-and-strict-programs") {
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
            models.forEach { shouldThrow<IllegalArgumentException> { ActiveSetQpSolver(QuadraticProgram.of(it)).solve() } }
        }
        test("active-set-qp/oversized-active-set-search-is-certified") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        repeat(11) { add(x le it) }
                        minimize(x.square())
                    },
                )
            ActiveSetQpSolver(program).solve().shouldBeInstanceOf<QpResult.Optimal>()
        }
    })
