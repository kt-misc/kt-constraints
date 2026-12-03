package io.github.gciatto.ktconstraints.test.solve

import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.model.Objective
import io.github.gciatto.ktconstraints.solve.incremental.CheckStatus
import io.github.gciatto.ktconstraints.solve.incremental.IncrementalConstraintSolver
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.kotest.core.spec.style.funSpec
import io.kotest.matchers.longs.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.time.TimeSource

/** Running check and optimize deadlines and cancellation on routes with incremental sessions. */
fun incrementalInterruptionContract(create: () -> IncrementalConstraintSolver) =
    funSpec {
        for (optimize in listOf(false, true)) {
            test("interruption/session/optimize=$optimize/running-timeout") {
                val model = interruptionModel()
                create().use { solver ->
                    solver.openSession(model).use { session ->
                        val started = TimeSource.Monotonic.markNow()
                        if (optimize) {
                            val result = session.optimize(Objective.Minimize(IntLiteral(0)), timeoutMillis = 300)
                            result.terminationReason shouldBe TerminationReason.TIMEOUT
                            (result.status in setOf(SolveStatus.UNKNOWN, SolveStatus.FEASIBLE)) shouldBe true
                        } else {
                            val result = session.check(timeoutMillis = 300)
                            result.status shouldBe CheckStatus.UNKNOWN
                            result.terminationReason shouldBe TerminationReason.TIMEOUT
                        }
                        started.elapsedNow().inWholeMilliseconds shouldBeLessThanOrEqual 3_000L
                    }
                }
            }
            test("interruption/session/optimize=$optimize/close-running-call") {
                val model = interruptionModel()
                create().use { solver ->
                    solver.openSession(model).use { session ->
                        coroutineScope {
                            val running =
                                async {
                                    if (optimize) {
                                        val result = session.optimize(Objective.Minimize(IntLiteral(0)), timeoutMillis = 10_000)
                                        (result.status in setOf(SolveStatus.UNKNOWN, SolveStatus.FEASIBLE)) shouldBe true
                                        result.terminationReason
                                    } else {
                                        val result = session.check(timeoutMillis = 10_000)
                                        result.status shouldBe CheckStatus.UNKNOWN
                                        result.terminationReason
                                    }
                                }
                            delay(200)
                            running.isCompleted shouldBe false
                            val started = TimeSource.Monotonic.markNow()
                            solver.close()
                            running.await() shouldBe TerminationReason.CANCELLED
                            started.elapsedNow().inWholeMilliseconds shouldBeLessThanOrEqual 3_000L
                        }
                    }
                }
            }
            test("interruption/session/optimize=$optimize/cancel-running-call") {
                val model = interruptionModel()
                create().use { solver ->
                    solver.openSession(model).use { session ->
                        coroutineScope {
                            val running =
                                async {
                                    if (optimize) {
                                        session.optimize(
                                            Objective.Minimize(IntLiteral(0)),
                                            timeoutMillis = 10_000,
                                        )
                                    } else {
                                        session.check(timeoutMillis = 10_000)
                                    }
                                }
                            delay(200)
                            running.isCompleted shouldBe false
                            val started = TimeSource.Monotonic.markNow()
                            running.cancel()
                            running.join()
                            session.close()
                            started.elapsedNow().inWholeMilliseconds shouldBeLessThanOrEqual 3_000L
                        }
                    }
                }
            }
        }
    }
