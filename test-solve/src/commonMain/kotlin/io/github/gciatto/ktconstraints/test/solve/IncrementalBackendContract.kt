package io.github.gciatto.ktconstraints.test.solve

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.model.ConstraintScope
import io.github.gciatto.ktconstraints.model.Objective
import io.github.gciatto.ktconstraints.solve.NumericTolerance
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.incremental.CheckStatus
import io.github.gciatto.ktconstraints.solve.spi.SolverBackend
import io.github.gciatto.ktconstraints.solve.spi.createIncrementalSolver
import io.github.gciatto.ktconstraints.solve.spi.exception.UnsupportedModelException
import io.github.gciatto.ktconstraints.solve.spi.incremental.asCheckResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.funSpec
import io.kotest.matchers.shouldBe

/** Session lifecycle and batch differentials for every route, restricted to its declared modelling capabilities. */
fun incrementalBackendContract(
    floatingPoint: Boolean = false,
    globals: Boolean = true,
    quadratic: Boolean = false,
    mixedInteger: Boolean = false,
    affineOnly: Boolean = floatingPoint,
    create: () -> SolverBackend,
) = funSpec {
    include(
        incrementalContract(unsatCores = quadratic && !floatingPoint, globals = globals, sparseDomains = !affineOnly) {
            create().createIncrementalSolver()
        },
    )
    include(
        incrementalOptimizationContract(realObjectives = quadratic && !floatingPoint, logic = !affineOnly) {
            create().createIncrementalSolver()
        },
    )

    test("session-differential/options-assumptions-and-frames-match-batch") {
        ConstraintScope.empty {
            val x = intVar("x", 0..9)
            val base = buildModel()
            val options = SolveOptions(solutionLimit = 1, timeoutMillis = 10_000)
            create().createIncrementalSolver().use { solver ->
                solver.openSession(base).use { session ->
                    val frame = session.push()
                    session.add(x ge 2)
                    val assumptions = listOf(x le 4)
                    val snapshot =
                        ConstraintScope
                            .of(base)
                            .apply {
                                add(x ge 2)
                                add(x le 4)
                                maximize(x)
                            }.buildModel()
                    val batch = solver.solve(snapshot, options)
                    val incremental = session.optimize(Objective.Maximize(x), assumptions, options)
                    incremental.status shouldBe batch.status
                    incremental.objectiveValue shouldBe batch.objectiveValue
                    incremental.terminationReason shouldBe batch.terminationReason
                    val checked = session.check(assumptions, options)
                    val satisfied = ConstraintScope.of(snapshot).apply { satisfy() }.buildModel()
                    val batchCheck = asCheckResult(solver.solve(satisfied, options))
                    checked.status shouldBe batchCheck.status
                    checked.terminationReason shouldBe batchCheck.terminationReason
                    session.popTo(frame)
                    session.optimize(Objective.Maximize(x), emptyList(), SolveOptions.DEFAULT).objectiveValue shouldBe
                        solver.solve(ConstraintScope.of(base).apply { maximize(x) }.buildModel()).objectiveValue
                    session.check(emptyList(), SolveOptions(timeoutMillis = 0)).status shouldBe CheckStatus.UNKNOWN
                }
            }
        }
    }

    test("session-differential/mixed-integer-quadratic-matches-batch").config(enabled = mixedInteger) {
        val model = ConstraintModel.of(QUADRATIC_CASES.first { it.name == "miqp/rounded-square" }.build)
        val options = SolveOptions(numericTolerance = NumericTolerance())
        create().createIncrementalSolver().use { solver ->
            val batch = solver.solve(model, options)
            solver.openSession(model).use { session ->
                val result = session.optimize(requireNotNull(model.objective), emptyList(), options)
                result.status shouldBe batch.status
                result.realObjectiveValue shouldBe batch.realObjectiveValue
                result.realBestBound shouldBe batch.realBestBound
            }
        }
    }

    test("session-differential/quadratic-objectives-and-tolerance-match-batch").config(enabled = quadratic) {
        ConstraintScope.empty {
            val x = realVar("x")
            add(x ge 0)
            add(x le 4)
            val base = buildModel()
            val objective = (x - 3).square()
            val options = SolveOptions(numericTolerance = NumericTolerance())
            create().createIncrementalSolver().use { solver ->
                solver.openSession(base).use { session ->
                    if (floatingPoint) {
                        shouldThrow<UnsupportedModelException> {
                            session.optimize(
                                Objective.MinimizeReal(objective),
                                emptyList(),
                                SolveOptions.DEFAULT,
                            )
                        }
                    }
                    val frame = session.push()
                    session.add(x le 2)
                    val snapshot =
                        ConstraintScope
                            .of(base)
                            .apply {
                                add(x le 2)
                                minimize(objective)
                            }.buildModel()
                    val batch = solver.solve(snapshot, options)
                    val incremental = session.optimize(Objective.MinimizeReal(objective), emptyList(), options)
                    incremental.status shouldBe batch.status
                    incremental.realObjectiveValue shouldBe batch.realObjectiveValue
                    incremental.realBestBound shouldBe batch.realBestBound
                    session.popTo(frame)
                    session.optimize(Objective.MinimizeReal(objective), emptyList(), options).realObjectiveValue shouldBe
                        solver.solve(ConstraintScope.of(base).apply { minimize(objective) }.buildModel(), options).realObjectiveValue
                }
            }
        }
    }
}
