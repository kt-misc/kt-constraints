@file:OptIn(io.github.gciatto.ktconstraints.solve.ExperimentalKtConstraintsApi::class)

package io.github.gciatto.ktconstraints.solve.linear.floating

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.stream.SolutionFound
import io.github.gciatto.ktconstraints.solve.stream.SolveCompleted
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

/** Unknown execution evidence never becomes a mathematical proof. */
class FloatingPointStreamSpec :
    FunSpec({
        for (withIncumbent in listOf(false, true)) {
            test("other status with incumbent $withIncumbent carries no proof") {
                val model =
                    ConstraintModel.of {
                        val x = intVar("x", 0..5)
                        minimize(x.square())
                    }
                var interrupted = false
                val run =
                    object : FloatingPointRun {
                        override suspend fun run(
                            program: QuadraticProgram,
                            timeoutMillis: Long?,
                        ) = FloatingPointOutcome(FloatingPointStatus.OTHER, if (withIncumbent) listOf(2.0) else null, "unconfirmed")

                        override fun interrupt() {
                            interrupted = true
                        }
                    }
                FloatingPointStream(
                    model,
                    QuadraticProgram.of(model),
                    SolveOptions.DEFAULT,
                    SolverDescriptor("test", "direct", emptySet()),
                    run,
                    {},
                ).use { stream ->
                    if (withIncumbent) stream.next().shouldBeInstanceOf<SolutionFound>()
                    val result = stream.next().shouldBeInstanceOf<SolveCompleted>().result
                    result.status shouldBe if (withIncumbent) SolveStatus.FEASIBLE else SolveStatus.UNKNOWN
                    result.terminationReason shouldBe TerminationReason.SOLVER_FAILURE
                    result.bestBound shouldBe null
                    result.realBestBound shouldBe null
                    interrupted shouldBe true
                    stream.next() shouldBe null
                }
            }
        }
    })
