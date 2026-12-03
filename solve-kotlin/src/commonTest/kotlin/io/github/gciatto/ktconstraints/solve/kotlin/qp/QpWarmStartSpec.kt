package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.integer.IntToReal
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.kotlin.lp.BranchAndBound
import io.github.gciatto.ktconstraints.solve.kotlin.lp.Relaxation
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.random.Random

/** Warm hints are untrusted and cannot alter exact QP evidence. */
class QpWarmStartSpec :
    FunSpec({
        test("seeded convex solves ignore infeasible foreign and degenerate hints") {
            val random = Random(9348)
            repeat(24) {
                val program =
                    QuadraticProgram.of(
                        ConstraintModel.of {
                            val x = realVar("x")
                            val y = realVar("y")
                            add(x ge 0)
                            add(y ge 0)
                            add((x + y) le 5)
                            add((x * 2 + y * 2) le 10)
                            minimize(
                                (x - Rational.of(random.nextLong(-4, 12), 3)).square() +
                                    (y - Rational.of(random.nextLong(-4, 12), 3)).square() + (x - y).square(),
                            )
                        },
                    )
                val problem = QuadraticProblem(program)
                val cold = ActiveSetQpSolver(program).solve().shouldBeInstanceOf<QpResult.Optimal>()
                val hints =
                    listOf(
                        QpWarmStart(cold.x, problem.inequalities),
                        QpWarmStart(listOf(Rational.of(99), Rational.of(-1)), problem.inequalities),
                        QpWarmStart(listOf(Rational.ZERO), problem.inequalities.reversed()),
                        QpWarmStart(active = problem.inequalities + problem.inequalities),
                    )
                hints.forEach { hint ->
                    val warm = ActiveSetQpSolver(program).solve(warmStart = hint).shouldBeInstanceOf<QpResult.Optimal>()
                    warm.objective shouldBe cold.objective
                    QuadraticCertificates.optimal(program, warm.x, warm.certificate.lambda, warm.certificate.mu) shouldBe true
                }
            }
        }

        test("parent points reduce iterations on branches excluding fractional optima") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val xs = List(4) { realVar("x$it") }
                        xs.forEach { add(it ge 0) }
                        minimize(xs.mapIndexed { i, x -> (x - Rational.of(5 * i + 7, 5)).square() }.reduce { a, b -> a + b })
                    },
                )
            val parent = ActiveSetQpSolver(program)
            parent.solve().shouldBeInstanceOf<QpResult.Optimal>()
            var hint = parent.warmStart
            var warmIterations = 0
            var coldIterations = 0
            val bounds = mutableMapOf<Int, Pair<Rational?, Rational?>>()
            repeat(4) { column ->
                bounds[column] = null to Rational.of(column + 1)
                val problem = QuadraticProblem(program, bounds)
                problem.feasible(hint.point) shouldBe false
                val cold = ActiveSetQpSolver(program, problem)
                val warm = ActiveSetQpSolver(program, problem)
                val expected = cold.solve().shouldBeInstanceOf<QpResult.Optimal>()
                val actual = warm.solve(warmStart = hint).shouldBeInstanceOf<QpResult.Optimal>()
                actual.objective shouldBe expected.objective
                QuadraticCertificates.optimal(program, actual.x, actual.certificate.lambda, actual.certificate.mu, problem) shouldBe true
                hint = warm.warmStart
                warmIterations += warm.iterations
                coldIterations += cold.iterations
            }
            warmIterations shouldBeLessThan coldIterations
        }

        test("a point from other bounds is discarded and infeasibility remains certified") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        add(x ge 0)
                        minimize((x - 3).square())
                    },
                )
            val parent = ActiveSetQpSolver(program)
            parent.solve()
            for (upper in listOf(1, -1)) {
                val problem = QuadraticProblem(program, mapOf(0 to (null to Rational.of(upper))))
                val cold = ActiveSetQpSolver(program, problem = problem).solve()
                val warm = ActiveSetQpSolver(program, problem = problem).solve(warmStart = parent.warmStart)
                when (cold) {
                    is QpResult.Optimal -> warm.shouldBeInstanceOf<QpResult.Optimal>().objective shouldBe cold.objective
                    is QpResult.Infeasible -> {
                        val refutation = warm.shouldBeInstanceOf<QpResult.Infeasible>()
                        QuadraticCertificates.infeasible(program, refutation.lambda, refutation.mu, problem) shouldBe true
                    }
                    else -> error("unexpected outcome")
                }
            }
        }
        test("MIQP warm and cold node searches return the same exact optimum") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = IntToReal(intVar("x", 0..4))
                        val y = IntToReal(intVar("y", 0..4))
                        add((x + y) ge Rational.of(7, 2))
                        minimize((x - Rational.of(7, 5)).square() + (y - Rational.of(9, 5)).square() + (x - y).square())
                    },
                )
            val cold =
                BranchAndBound(QuadraticRelaxation(program, warmStarts = false))
                    .maximize()
                    .shouldBeInstanceOf<BranchAndBound.Outcome.Optimal>()
            val warm =
                BranchAndBound(QuadraticRelaxation(program))
                    .maximize()
                    .shouldBeInstanceOf<BranchAndBound.Outcome.Optimal>()
            warm.incumbent.score shouldBe cold.incumbent.score
        }
        test("pending siblings restore their own parent hints") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = IntToReal(intVar("x", 0..4))
                        val y = IntToReal(intVar("y", 0..4))
                        add((x + y) ge Rational.of(7, 2))
                        minimize((x - Rational.of(7, 5)).square() + (y - Rational.of(9, 5)).square() + (x - y).square())
                    },
                )
            val delegate = QuadraticRelaxation(program)
            val parents = mutableMapOf<List<Relaxation.Tightening>, List<Rational>>()
            var restored: List<Rational>? = null
            var children = 0
            val relaxation =
                object : Relaxation by delegate {
                    override fun saveWarmStart(): () -> Unit {
                        val parent = delegate.values()
                        val restore = delegate.saveWarmStart()
                        return {
                            restored = parent
                            restore()
                        }
                    }

                    override suspend fun solve(
                        score: Map<Int, Rational>,
                        bounds: List<Relaxation.Tightening>,
                        feasibility: Boolean,
                    ): Relaxation.Result {
                        if (bounds.isNotEmpty()) {
                            restored shouldBe parents[bounds.dropLast(1)]
                            children++
                        }
                        val result = delegate.solve(score, bounds, feasibility)
                        if (result is Relaxation.Result.Optimal) parents[bounds] = delegate.values()
                        return result
                    }
                }
            BranchAndBound(relaxation).maximize().shouldBeInstanceOf<BranchAndBound.Outcome.Optimal>()
            (children > 2) shouldBe true
        }
    })
