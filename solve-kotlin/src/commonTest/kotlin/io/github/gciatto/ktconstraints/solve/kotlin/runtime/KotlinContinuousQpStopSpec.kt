package io.github.gciatto.ktconstraints.solve.kotlin.runtime

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.kotlin.KotlinBackend
import io.github.gciatto.ktconstraints.solve.kotlin.lp.SimplexStopped
import io.github.gciatto.ktconstraints.solve.kotlin.qp.ActiveSetQpSolver
import io.github.gciatto.ktconstraints.solve.kotlin.qp.VerifiedQpSolver
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.stream.SolveCompleted
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

/** Continuous QP interruption must propagate through both numerical proposals and exact fallback. */
class KotlinContinuousQpStopSpec :
    FunSpec({
        test("a timeout while the continuous solver is running emits UNKNOWN TIMEOUT") {
            val model =
                ConstraintModel.of {
                    val x = realVar("x")
                    minimize((x - 3).square())
                }
            var invoked = false
            KotlinQuadraticStream(
                model,
                SolveOptions(timeoutMillis = 20),
                KotlinBackend().descriptor,
                {},
                QuadraticProgram.of(model),
                solver = { _, stopped ->
                    invoked = true
                    while (!stopped()) {
                        // Exercise the real stream deadline from inside a running continuous solve.
                    }
                    throw SimplexStopped()
                },
            ).use { stream ->
                val result = stream.next().shouldBeInstanceOf<SolveCompleted>().result
                invoked shouldBe true
                result.status shouldBe SolveStatus.UNKNOWN
                result.terminationReason shouldBe TerminationReason.TIMEOUT
                result.realBestBound shouldBe null
                stream.next() shouldBe null
            }
        }

        test("cancelling a running continuous solve reaches its stop probe") {
            val model =
                ConstraintModel.of {
                    val x = realVar("x")
                    minimize(x.square())
                }
            lateinit var stream: KotlinQuadraticStream
            stream =
                KotlinQuadraticStream(
                    model,
                    SolveOptions.DEFAULT,
                    KotlinBackend().descriptor,
                    {},
                    QuadraticProgram.of(model),
                    solver = { _, stopped ->
                        stream.cancel()
                        stopped() shouldBe true
                        throw SimplexStopped()
                    },
                )
            stream.use {
                val result = it.next().shouldBeInstanceOf<SolveCompleted>().result
                result.status shouldBe SolveStatus.UNKNOWN
                result.terminationReason shouldBe TerminationReason.CANCELLED
                it.next() shouldBe null
            }
        }

        test("exact and accelerated solvers poll during continuous work") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        add(x ge 0)
                        minimize((x - 3).square())
                    },
                )
            var exactPolls = 0
            shouldThrow<SimplexStopped> { ActiveSetQpSolver(program, stopped = { ++exactPolls > 2 }).solve() }
            var floatingPolls = 0
            shouldThrow<SimplexStopped> { VerifiedQpSolver.solve(program, stopped = { ++floatingPolls > 2 }) }
        }
    })
