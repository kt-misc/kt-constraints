package io.github.gciatto.ktconstraints.solve.z3

import io.github.gciatto.ktconstraints.core.evaluation.GroundEvaluator
import io.github.gciatto.ktconstraints.core.real.RealExpr
import io.github.gciatto.ktconstraints.core.real.RealVar
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.model.ConstraintScope
import io.github.gciatto.ktconstraints.model.Objective
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverCapability
import io.github.gciatto.ktconstraints.solve.incremental.CheckStatus
import io.github.gciatto.ktconstraints.solve.incremental.IncrementalConstraintSolver
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.test.solve.QUADRATIC_CASES
import io.kotest.core.spec.style.funSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.shouldBe

/** Nonlinear evidence and exact decoding exercised through each real Z3 binding. */
fun z3NonlinearContract(create: () -> IncrementalConstraintSolver) =
    funSpec {
        test("z3-nonlinear/rational-product-witness") {
            ConstraintScope.empty {
                val x = realVar("x")
                val y = realVar("y")
                add((x * y) eq 1)
                create().use { solver ->
                    val result = solver.solve(buildModel())
                    result.status shouldBe SolveStatus.FEASIBLE
                    val full = requireNotNull(result.assignment)
                    GroundEvaluator.evaluate((x * y) eq 1, full) shouldBe true
                    solver.openSession(buildModel()).use { it.check().status shouldBe CheckStatus.SATISFIABLE }
                }
            }
        }

        test("z3-nonlinear/irrational-witness-is-unknown-even-when-hidden") {
            val model =
                ConstraintModel.of {
                    val x = realVar("x")
                    add(x.square() eq 2)
                    project()
                }
            create().use { solver ->
                val result = solver.solve(model)
                result.status shouldBe SolveStatus.UNKNOWN
                result.assignment shouldBe null
                result.metadata.messages.any { it.contains("not an exact rational") } shouldBe true
                solver.openSession(model).use { session ->
                    val checked = session.check()
                    checked.status shouldBe CheckStatus.UNKNOWN
                    checked.assignment shouldBe null
                    checked.metadata.messages.any { it.contains("not an exact rational") } shouldBe true
                    val x = model.variables.filterIsInstance<RealVar>().single()
                    session.optimize(Objective.MinimizeReal(x)).status shouldBe SolveStatus.UNKNOWN
                }
            }
        }

        test("z3-nonlinear/negative-square-is-refuted") {
            val model =
                ConstraintModel.of {
                    val x = realVar("x")
                    add(x.square() lt 0)
                }
            create().use { solver ->
                solver.solve(model).status shouldBe SolveStatus.INFEASIBLE
                solver.openSession(model).use { it.check().status shouldBe CheckStatus.UNSATISFIABLE }
            }
        }

        test("z3-nonlinear/incomplete-optimization-stays-unknown") {
            val model = ConstraintModel.of(QUADRATIC_CASES.single { it.name == "qp/concave-maximum" }.build)
            create().use { solver ->
                val result = solver.solve(model, SolveOptions(timeoutMillis = 2_000))
                result.status shouldBe SolveStatus.UNKNOWN
                result.assignment shouldBe null
                result.realBestBound shouldBe null
                result.metadata.messages.any { it.contains("unknown") } shouldBe true
                solver.openSession(model).use { session ->
                    val optimized = session.optimize(requireNotNull(model.objective), timeoutMillis = 2_000)
                    optimized.status shouldBe SolveStatus.UNKNOWN
                    optimized.realBestBound shouldBe null
                }
            }
        }

        test("z3-nonlinear/unboundedness-needs-confirmation") {
            val model =
                ConstraintModel.of {
                    val x = realVar("x")
                    minimize(-x.square())
                }
            create().use { solver ->
                val result = solver.solve(model, SolveOptions(timeoutMillis = 2_000))
                (result.status in setOf(SolveStatus.UNKNOWN, SolveStatus.FEASIBLE)) shouldBe true
                result.realBestBound shouldBe null
                solver.openSession(model).use { session ->
                    val optimized = session.optimize(requireNotNull(model.objective), timeoutMillis = 2_000)
                    (optimized.status in setOf(SolveStatus.UNKNOWN, SolveStatus.FEASIBLE)) shouldBe true
                    optimized.realBestBound shouldBe null
                }
            }
        }

        test("z3-nonlinear/incomplete-quadratic-fragments-are-not-advertised") {
            create().use { solver ->
                val capabilities = solver.descriptor.capabilities
                listOf(
                    SolverCapability.CONVEX_QP,
                    SolverCapability.CONVEX_MIQP,
                    SolverCapability.NONCONVEX_QP,
                    SolverCapability.NONCONVEX_MIQP,
                ).none { it in capabilities } shouldBe true
            }
        }

        // Audit the shared cases without promising the QP contract: unknown is allowed, false proofs are not.
        withTests(nameFn = { "z3-nonlinear/audit/${it.name}" }, QUADRATIC_CASES) { case ->
            val model = ConstraintModel.of(case.build)
            create().use { solver ->
                val result = solver.solve(model, SolveOptions(timeoutMillis = 2_000))
                (result.status in setOf(case.status, SolveStatus.FEASIBLE, SolveStatus.UNKNOWN)) shouldBe true
                if (result.status == SolveStatus.OPTIMAL) result.realObjectiveValue shouldBe case.optimum
                result.assignment?.let { full ->
                    model.constraints.all { GroundEvaluator.evaluate(it, full) } shouldBe true
                    val objective = requireNotNull(model.objective).expression as RealExpr
                    result.realObjectiveValue shouldBe GroundEvaluator.evaluate(objective, full)
                }
                if (result.status == SolveStatus.UNKNOWN) result.realBestBound shouldBe null
            }
        }
    }
