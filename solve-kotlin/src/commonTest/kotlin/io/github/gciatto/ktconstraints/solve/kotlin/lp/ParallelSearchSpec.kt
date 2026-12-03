package io.github.gciatto.ktconstraints.solve.kotlin.lp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.integer.IntToReal
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.kotlin.KotlinBackend
import io.github.gciatto.ktconstraints.solve.kotlin.KotlinConfiguration
import io.github.gciatto.ktconstraints.solve.kotlin.qp.QuadraticRelaxation
import io.github.gciatto.ktconstraints.solve.linear.LinearProgram
import io.github.gciatto.ktconstraints.solve.linear.LinearSolution
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.spi.createIncrementalSolver
import io.github.gciatto.ktconstraints.test.solve.benchmark.LinearCatalogue
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.random.Random

/** Differential checks of isolated workers and the coordinator's proof and interruption evidence. */
class ParallelSearchSpec :
    FunSpec({
        for (workers in listOf(2, 4)) {
            test("$workers workers match every linear catalogue family") {
                for (builder in LinearCatalogue.builders()) {
                    val program = LinearProgram.of(builder().model)
                    val goal = requireNotNull(program.objective)
                    val sign = if (goal.maximize) Rational.ONE else Rational.of(-1)
                    val score = goal.terms.mapValues { it.value * sign }
                    val expected = BranchAndBound(program).maximize(score).shouldBeInstanceOf<BranchAndBound.Outcome.Optimal>()
                    val search = BranchAndBound(program)
                    val result =
                        search
                            .maximizeParallel(workers, { stop -> LinearRelaxation(program, stop) }, score)
                            .shouldBeInstanceOf<BranchAndBound.Outcome.Optimal>()
                    result.incumbent.score shouldBe expected.incumbent.score
                    LinearSolution(program, result.incumbent.values).isFeasible shouldBe true
                    search.statistics().getValue("workers") shouldBe workers.toString()
                }
            }

            test("$workers workers reach batch streams and linear session optimization") {
                val backend = KotlinBackend(KotlinConfiguration(workers = workers))
                val linear = LinearCatalogue.multiKnapsack(12, 1).model
                val quadratic =
                    ConstraintModel.of {
                        val x = IntToReal(intVar("x", 0..5))
                        minimize((x - Rational.of(12, 5)).square())
                    }
                backend.createSolver().use { solver ->
                    for (model in listOf(linear, quadratic)) {
                        val result = solver.solve(model)
                        result.status shouldBe SolveStatus.OPTIMAL
                        result.metadata.statistics["workers"] shouldBe workers.toString()
                    }
                }
                backend.createIncrementalSolver().use { solver ->
                    solver.openSession(linear).use { session ->
                        val result = session.optimize(requireNotNull(linear.objective))
                        result.status shouldBe SolveStatus.OPTIMAL
                        result.metadata.statistics["workers"] shouldBe workers.toString()
                    }
                }
            }

            test("$workers workers enforce prepared root cuts") {
                val program = LinearProgram.of(LinearCatalogue.multiKnapsack(12, 1).model)
                val score = requireNotNull(program.objective).terms
                val expected = BranchAndBound(program).maximize(score).shouldBeInstanceOf<BranchAndBound.Outcome.Optimal>()
                val search = BranchAndBound(program, cutRounds = 3)
                val result =
                    search
                        .maximizeParallel(workers, { stop -> LinearRelaxation(program, stop) }, score)
                        .shouldBeInstanceOf<BranchAndBound.Outcome.Optimal>()
                result.incumbent.score shouldBe expected.incumbent.score
                (search.statistics().getValue("cuts").toInt() > 0) shouldBe true
            }

            test("$workers workers match seeded convex MIQPs") {
                val random = Random(87123)
                repeat(12) {
                    val a = Rational.of(random.nextLong(-3, 10), 3)
                    val b = Rational.of(random.nextLong(-3, 10), 4)
                    val program =
                        QuadraticProgram.of(
                            ConstraintModel.of {
                                val x = IntToReal(intVar("x", 0..3))
                                val y = IntToReal(intVar("y", 0..3))
                                val z = realVar("z")
                                add(z ge 0)
                                add((x + y + z) ge Rational.of(5, 2))
                                minimize((x - a).square() + (y - b).square() * 2 + (z - x + y).square())
                            },
                        )
                    val expected =
                        BranchAndBound(QuadraticRelaxation(program))
                            .maximize()
                            .shouldBeInstanceOf<BranchAndBound.Outcome.Optimal>()
                    val result =
                        BranchAndBound(QuadraticRelaxation(program))
                            .maximizeParallel(workers, { stop -> QuadraticRelaxation(program, stop) })
                            .shouldBeInstanceOf<BranchAndBound.Outcome.Optimal>()
                    result.incumbent.score shouldBe expected.incumbent.score
                    LinearSolution(program.linear, result.incumbent.values).isFeasible shouldBe true
                }
            }

            test("$workers workers require integer feasibility before unboundedness") {
                for (infeasible in listOf(false, true)) {
                    val program =
                        LinearProgram.of(
                            ConstraintModel.of {
                                val x = IntToReal(intVar("x", 0..2))
                                val y = realVar("y")
                                if (infeasible) add(x eq Rational.of(1, 2)) else add(x ge Rational.of(1, 2))
                                maximize(y)
                            },
                        )
                    BranchAndBound(program).maximizeParallel(
                        workers,
                        { stop -> LinearRelaxation(program, stop) },
                        requireNotNull(program.objective).terms,
                    ) shouldBe
                        if (infeasible) BranchAndBound.Outcome.Infeasible else BranchAndBound.Outcome.Unbounded
                }
            }

            test("$workers workers retain valid evidence on interruption") {
                val program = LinearProgram.of(LinearCatalogue.multiKnapsack(12, 1).model)
                val score = requireNotNull(program.objective).terms
                val optimum =
                    BranchAndBound(program)
                        .maximize(score)
                        .shouldBeInstanceOf<BranchAndBound.Outcome.Optimal>()
                        .incumbent.score
                var interruptions = 0
                var incumbents = 0
                for (limit in listOf(1, 2, 4, 8, 16, 32, 64, 128)) {
                    val search = BranchAndBound(program)
                    val failure =
                        runCatching {
                            search.maximizeParallel(workers, { stop ->
                                var polls = 0
                                LinearRelaxation(program, { stop() || ++polls > limit })
                            }, score)
                        }.exceptionOrNull()
                    if (failure is SimplexStopped) {
                        interruptions++
                        search.bestBound()?.let { (it >= optimum) shouldBe true }
                        search.incumbent?.let {
                            incumbents++
                            LinearSolution(program, it.values).isFeasible shouldBe true
                            (it.score <= optimum) shouldBe true
                        }
                    }
                }
                (interruptions > 0) shouldBe true
                // Later limits exercise incumbent preservation as well as root interruption.
                (incumbents > 0) shouldBe true
            }

            test("$workers workers preserve a rounded incumbent when children interrupt") {
                val program =
                    QuadraticProgram.of(
                        ConstraintModel.of {
                            val x = IntToReal(intVar("x", 0..5))
                            minimize((x - Rational.of(12, 5)).square())
                        },
                    )
                val search = BranchAndBound(QuadraticRelaxation(program))
                shouldThrow<SimplexStopped> {
                    search.maximizeParallel(workers, { stop ->
                        val delegate = QuadraticRelaxation(program, stop)
                        object : Relaxation by delegate {
                            override fun saveWorkerWarmStart(): (Relaxation) -> Unit = {}

                            override suspend fun solve(
                                score: Map<Int, Rational>,
                                bounds: List<Relaxation.Tightening>,
                                feasibility: Boolean,
                            ): Relaxation.Result {
                                if (bounds.isNotEmpty()) throw SimplexStopped()
                                return delegate.solve(score, bounds, feasibility)
                            }
                        }
                    })
                }
                val incumbent = requireNotNull(search.incumbent)
                LinearSolution(program.linear, incumbent.values).isFeasible shouldBe true
                incumbent.score shouldBe DeltaRational.of(-Rational.of(4, 25))
                requireNotNull(search.bestBound()) shouldBe DeltaRational.ZERO
            }

            test("$workers workers interrupt on unknown QP evidence") {
                val program =
                    QuadraticProgram.of(
                        ConstraintModel.of {
                            val x = IntToReal(intVar("x", 0..5))
                            minimize((x - Rational.of(12, 5)).square())
                        },
                    )
                val search = BranchAndBound(QuadraticRelaxation(program))
                shouldThrow<SimplexStopped> {
                    search.maximizeParallel(workers, { stop -> QuadraticRelaxation(program, stop, iterationBudget = 0) })
                }
                search.incumbent shouldBe null
                search.bestBound() shouldBe null
            }
        }
    })
