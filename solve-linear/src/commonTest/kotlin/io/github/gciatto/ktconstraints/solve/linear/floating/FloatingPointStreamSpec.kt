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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.ExperimentalTime
import kotlin.time.TestTimeSource

/** Unknown execution evidence never becomes a mathematical proof. */
@OptIn(ExperimentalTime::class)
class FloatingPointStreamSpec :
    FunSpec({
        for (translationMillis in listOf(40L, 100L, 120L)) {
            test("translation consumes the solve budget: $translationMillis ms") {
                val model = ConstraintModel.empty()
                val clock = TestTimeSource()
                var received: Long? = null
                val run =
                    object : FloatingPointRun {
                        override suspend fun run(
                            program: QuadraticProgram,
                            timeoutMillis: Long?,
                        ): FloatingPointOutcome {
                            received = timeoutMillis
                            return FloatingPointOutcome(FloatingPointStatus.TIME_LIMIT, null)
                        }

                        override fun interrupt() = Unit
                    }
                FloatingPointStream(
                    model = model,
                    translate = {
                        clock += translationMillis.milliseconds
                        QuadraticProgram.of(model)
                    },
                    options = SolveOptions(timeoutMillis = 100),
                    descriptor = SolverDescriptor("test", "direct", emptySet()),
                    run = run,
                    started = clock.markNow(),
                    onClosed = {},
                ).use { stream ->
                    val result = stream.next().shouldBeInstanceOf<SolveCompleted>().result
                    result.status shouldBe SolveStatus.UNKNOWN
                    result.terminationReason shouldBe TerminationReason.TIMEOUT
                    received shouldBe if (translationMillis < 100) 100 - translationMillis else null
                }
            }
        }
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
                    { QuadraticProgram.of(model) },
                    SolveOptions.DEFAULT,
                    SolverDescriptor("test", "direct", emptySet()),
                    run,
                    onClosed = {},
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
