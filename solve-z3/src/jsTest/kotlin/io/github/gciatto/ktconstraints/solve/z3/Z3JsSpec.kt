package io.github.gciatto.ktconstraints.solve.z3

import io.github.gciatto.ktconstraints.core.bool.BoolLiteral
import io.github.gciatto.ktconstraints.core.domain.IntDomain
import io.github.gciatto.ktconstraints.core.global.counting.AllDifferent
import io.github.gciatto.ktconstraints.core.global.extensional.Element
import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.core.integer.IntVar
import io.github.gciatto.ktconstraints.core.integer.arithmetic.LinearSum
import io.github.gciatto.ktconstraints.core.integer.relation.IntEquality
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.model.ConstraintScope
import io.github.gciatto.ktconstraints.solve.ConstraintSolver
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverCapability
import io.github.gciatto.ktconstraints.solve.incremental.CheckStatus
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.spi.store.SatisfiabilityStore
import io.github.gciatto.ktconstraints.solve.spi.withSolver
import io.github.gciatto.ktconstraints.solve.stream.SolutionFound
import io.github.gciatto.ktconstraints.solve.stream.SolveCompleted
import io.github.gciatto.ktconstraints.test.solve.incrementalContract
import io.github.gciatto.ktconstraints.test.solve.incrementalOptimizationContract
import io.github.gciatto.ktconstraints.test.solve.linearProgrammingContract
import io.github.gciatto.ktconstraints.test.solve.oracle.FiniteOracle
import io.github.gciatto.ktconstraints.test.solve.solverContract
import io.github.gciatto.ktconstraints.test.solve.storeContract
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.gciatto.kt.math.BigInteger

/** Official z3-solver Wasm on Node or an isolated browser: shared contracts, exact integers, oracle differential and interruption. */
class Z3JsSpec :
    FunSpec({
        val isolated = js("typeof window === 'undefined' || globalThis.crossOriginIsolated === true") as Boolean
        if (!isolated) {
            test("z3-js/requires-node-or-a-cross-origin-isolated-browser").config(enabled = false) {}
        } else {
            var backend: Z3JsBackend? = null
            var loadFailure: Throwable? = null
            // Kotest JS drops a spec whose beforeSpec throws, so report load failures from every test instead.
            beforeSpec { backend = runCatching { Z3JsBackend.load() }.onFailure { loadFailure = it }.getOrNull() }
            val loaded = { backend ?: throw IllegalStateException("z3-solver did not load: $loadFailure", loadFailure) }
            afterSpec { backend?.close() }

            // A z3-solver module never releases its Wasm memory, so a fresh one per load exhausted Windows after a few.
            test("z3-js/loads-share-one-module") {
                val first = Z3JsBackend.load()
                val second = Z3JsBackend.load()
                try {
                    (first.api === second.api) shouldBe true
                } finally {
                    first.close()
                }
                second.createSolver().use { it.solve(pigeonhole(holes = 2)).status } shouldBe SolveStatus.INFEASIBLE
                second.close()
            }

            test("z3-js/many-sequential-loads-keep-working") {
                repeat(20) {
                    Z3JsBackend.load().use { z3 ->
                        z3.createSolver().use { it.solve(pigeonhole(holes = 2)).status } shouldBe SolveStatus.INFEASIBLE
                    }
                }
            }

            include(solverContract(realObjectives = true) { loaded().createSolver() })

            include(linearProgrammingContract { loaded().createSolver() })
            include(incrementalContract { loaded().createSolver() })
            include(incrementalOptimizationContract { loaded().createSolver() })
            include(storeContract(propagates = false) { SatisfiabilityStore.of(loaded().createSolver()) })
            include(z3OptimizationContract { loaded().createSolver() })
            include(z3RealContract { loaded().createSolver() })
            include(z3NonlinearContract { loaded().createSolver() })
            include(z3BitVecContract { loaded().createSolver() })

            test("z3-js/route-identifies-the-wasm-binding") {
                val selected = loaded()
                selected.descriptor.id shouldBe "z3/wasm"
                selected.descriptor.capabilities.containsAll(setOf(SolverCapability.REAL_ARITHMETIC, SolverCapability.BITVECTORS)) shouldBe
                    true
                selected.availability().available shouldBe true
                selected.withSolver { it.solve(ConstraintModel.empty()).descriptor shouldBe selected.descriptor }
            }

            test("z3-js/integers-beyond-64-bits-are-exact") {
                val huge = BigInteger.of("1000000000000000000000000000001")
                ConstraintScope.empty {
                    val x = intVar("x", IntDomain.of(-huge, huge))
                    add(
                        IntEquality(LinearSum(listOf(x), listOf(BigInteger.TWO), BigInteger.ONE), IntLiteral(huge + huge + BigInteger.ONE)),
                    )
                    loaded().createSolver().use { solver ->
                        val result = solver.solve(buildModel())
                        result.status shouldBe SolveStatus.FEASIBLE
                        result.assignment?.valueOf(x) shouldBe huge
                    }
                }
            }

            test("z3-js/element-definedness-matches-the-oracle") {
                ConstraintScope.empty {
                    val index = intVar("i", -1..4)
                    val value = intVar("v", -2..3)
                    add(IntEquality(Element(index, listOf(IntLiteral(-2), value, IntLiteral(3))), value))
                    val model = buildModel()
                    answers(loaded().createSolver(), model, index, value) shouldBe answers(FiniteOracle(), model, index, value)
                }
            }

            test("z3-js/owned-deadline-stops-a-hard-check") {
                loaded().createSolver().use { solver ->
                    val result = solver.solve(pigeonhole(), SolveOptions(timeoutMillis = 200))
                    result.status shouldBe SolveStatus.UNKNOWN
                    result.terminationReason shouldBe TerminationReason.TIMEOUT
                }
            }

            test("z3-js/session-stays-usable-after-a-cancelled-check") {
                loaded().createSolver().use { solver ->
                    solver.openSession(pigeonhole()).use { session ->
                        withTimeoutOrNull(300) { session.check() } shouldBe null
                        session.check(listOf(BoolLiteral(false))).status shouldBe CheckStatus.UNSATISFIABLE
                    }
                }
            }

            test("z3-js/session-close-interrupts-an-active-check") {
                val solver = loaded().createSolver()
                val session = solver.openSession(pigeonhole())
                coroutineScope {
                    val check = async { session.check() }
                    delay(300)
                    solver.close()
                    val result = check.await()
                    result.status shouldBe CheckStatus.UNKNOWN
                    result.terminationReason shouldBe TerminationReason.CANCELLED
                }
            }
        }
    })

private fun pigeonhole(holes: Int = 12): ConstraintModel =
    ConstraintModel.of {
        add(AllDifferent((0..holes).map { intVar("p$it", 0 until holes) }))
    }

private suspend fun answers(
    solver: ConstraintSolver,
    model: ConstraintModel,
    first: IntVar,
    second: IntVar,
): Set<List<BigInteger?>> =
    solver.use {
        val values = mutableSetOf<List<BigInteger?>>()
        solver.solutions(model).use { stream ->
            var event = stream.next()
            while (event is SolutionFound) {
                values += listOf(event.assignment.valueOf(first), event.assignment.valueOf(second))
                event = stream.next()
            }
            check(event is SolveCompleted && event.result.terminationReason == TerminationReason.COMPLETED) { "Missing completion" }
        }
        values
    }
