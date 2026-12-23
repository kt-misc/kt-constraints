package io.github.gciatto.ktconstraints.solve.kotlin

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.domain.IntDomain
import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntProduct
import io.github.gciatto.ktconstraints.core.integer.relation.IntEquality
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.model.ConstraintScope
import io.github.gciatto.ktconstraints.solve.SolverCapability
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.spi.withSolver
import io.github.gciatto.ktconstraints.test.solve.differentialContract
import io.github.gciatto.ktconstraints.test.solve.incrementalBackendContract
import io.github.gciatto.ktconstraints.test.solve.linearProgrammingContract
import io.github.gciatto.ktconstraints.test.solve.quadraticProgrammingContract
import io.github.gciatto.ktconstraints.test.solve.solverContract
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.gciatto.kt.math.BigInteger

class KotlinBackendSpec :
    FunSpec({
        include(solverContract(realObjectives = true) { KotlinBackend().createSolver() })
        include(
            incrementalBackendContract(
                floatingPoint = false,
                globals = true,
                quadratic = true,
                mixedInteger = true,
            ) {
                KotlinBackend()
            },
        )
        include(linearProgrammingContract { KotlinBackend().createSolver() })
        include(
            quadraticProgrammingContract(mixedInteger = SolverCapability.CONVEX_MIQP in KotlinBackend().descriptor.capabilities) {
                KotlinBackend().createSolver()
            },
        )
        include(differentialContract("kotlin") { KotlinBackend().createSolver() })

        test("quadratic-programs-beyond-active-set-enumeration-are-optimal") {
            // Least squares towards (1, 2, …, 8) inside the box [0, 4]⁸: sixteen bounds, the upper half active.
            val model =
                ConstraintModel.of {
                    val xs = List(8) { realVar("x$it") }
                    xs.forEach {
                        add(it ge 0)
                        add(it le 4)
                    }
                    minimize(xs.withIndex().map { (i, x) -> (x - (i + 1)).square() }.reduce { a, b -> a + b })
                }
            val result = KotlinBackend().withSolver { it.solve(model) }
            result.status shouldBe SolveStatus.OPTIMAL
            result.realObjectiveValue shouldBe Rational.of(1 + 4 + 9 + 16)
        }

        test("route is available without an external runtime") {
            val backend = KotlinBackend()
            backend.descriptor.id shouldBe "kotlin/direct"
            backend.isAvailable() shouldBe true
        }

        test("finite integers and intermediate products remain exact above Long") {
            val base = BigInteger.ONE shl 80
            ConstraintScope.empty {
                val x = intVar("x", IntDomain.of(base, base + 2))
                add(IntEquality(IntProduct(x, x), IntLiteral((base + 1) * (base + 1))))
                KotlinBackend().withSolver { solver ->
                    val result = solver.solve(buildModel())
                    result.status shouldBe SolveStatus.FEASIBLE
                    result.assignment?.valueOf(x) shouldBe base + 1
                }
            }
        }

        test("minimizing a negative product is not machine wrapping arithmetic") {
            val model =
                ConstraintModel.of {
                    val x = intVar("x", -7..5)
                    val y = intVar("y", -3..4)
                    minimize(IntProduct(x, y))
                }
            KotlinBackend().withSolver { solver ->
                solver.solve(model).objectiveValue shouldBe BigInteger.of(-28)
            }
        }
    })
