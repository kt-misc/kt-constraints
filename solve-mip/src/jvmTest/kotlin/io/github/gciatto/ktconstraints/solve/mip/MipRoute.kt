package io.github.gciatto.ktconstraints.solve.mip

import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntProduct
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntSum
import io.github.gciatto.ktconstraints.core.integer.arithmetic.LinearSum
import io.github.gciatto.ktconstraints.core.integer.relation.IntEquality
import io.github.gciatto.ktconstraints.core.integer.relation.IntLessThan
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.model.ConstraintScope
import io.github.gciatto.ktconstraints.solve.NumericTolerance
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverCapability
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.spi.exception.UnsupportedModelException
import io.github.gciatto.ktconstraints.solve.spi.withSolver
import io.github.gciatto.ktconstraints.test.solve.DifferentialCase
import io.github.gciatto.ktconstraints.test.solve.differentialContract
import io.github.gciatto.ktconstraints.test.solve.incrementalBackendContract
import io.github.gciatto.ktconstraints.test.solve.linearProgrammingContract
import io.github.gciatto.ktconstraints.test.solve.solverContract
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.funSpec
import io.kotest.matchers.shouldBe
import org.gciatto.kt.math.BigInteger
import kotlin.random.Random

/** Every OR-Tools MIP route's capabilities: no enumeration, and reals only in floating point. */
private val CAPABILITIES =
    setOf(
        SolverCapability.SATISFACTION,
        SolverCapability.OPTIMIZATION,
        SolverCapability.INCREMENTAL_ASSERTIONS,
        SolverCapability.INCREMENTAL_OPTIMIZATION,
        SolverCapability.INTEGER_ARITHMETIC,
        SolverCapability.GLOBAL_CONSTRAINTS,
        SolverCapability.REAL_ARITHMETIC,
        SolverCapability.FLOATING_POINT_REALS,
    )

/** Shared tests of one OR-Tools MIP route: contract, numeric guards, oracle differentials and exact optima. */
fun mipRoute(
    id: String,
    backend: () -> OrToolsMipBackend,
) = funSpec {
    val unsupported = "OR-Tools HiGHS lacks interruption; mandatory per-solve limit".takeIf { id == "highs/or-tools" }
    include(solverContract(enumeration = false, cancellationUnsupported = unsupported) { backend().createSolver() })
    include(incrementalBackendContract(floatingPoint = true, globals = true, affineOnly = false) { backend() })
    include(linearProgrammingContract(NumericTolerance(), cancellationUnsupported = unsupported) { backend().createSolver() })

    test("$id/runtime-is-available-and-does-not-enumerate") {
        val instance = backend()
        instance.availability().available shouldBe true
        instance.descriptor.id shouldBe id
        instance.descriptor.capabilities shouldBe CAPABILITIES
    }

    test("$id/out-of-range-models-are-rejected-before-execution") {
        val model =
            ConstraintModel.of {
                intVar("x", 0..2_000_000)
            }
        backend().support(model).isSupported shouldBe false
        backend().withSolver { solver -> shouldThrow<UnsupportedModelException> { solver.solve(model) } }
    }

    include(
        differentialContract(
            id,
            enumeration = false,
            DifferentialCase.catalogue().filter {
                it.name !=
                    DifferentialCase.NONLINEAR_PRODUCTS
            },
        ) {
            backend().createSolver()
        },
    )

    test("$id/objectives-near-the-limit-are-exact-and-optimal") {
        ConstraintScope.empty {
            val x = intVar("x", -100_000..300_000)
            val hidden = intVar("hidden", 0..3)
            add(IntLessThan(x, IntSum(IntProduct(IntLiteral(100_000), hidden), IntLiteral(-7))))
            maximize(LinearSum(listOf(x, hidden), listOf(BigInteger.of(3), BigInteger.ONE), BigInteger.ONE))
            project(x)
            backend().withSolver { solver ->
                val result = solver.solve(buildModel())
                result.status shouldBe SolveStatus.OPTIMAL
                result.assignment?.valueOf(x) shouldBe BigInteger.of(299_992)
                result.objectiveValue shouldBe BigInteger.of(899_980)
                result.bestBound shouldBe result.objectiveValue
                result.assignment?.valueOf(hidden) shouldBe null
            }
        }
    }

    test("$id/deadline-during-a-hard-search-is-not-infeasibility") {
        backend().withSolver { solver ->
            val result = solver.solve(marketSplit(), SolveOptions(timeoutMillis = 300))
            result.status shouldBe SolveStatus.UNKNOWN
            result.terminationReason shouldBe TerminationReason.TIMEOUT
        }
    }
}

/** A market-split instance: few equalities over binaries, notoriously hard for LP-based branch and bound. */
internal fun marketSplit(): ConstraintModel {
    val random = Random(7)
    return ConstraintModel.of {
        val xs = (0 until 40).map { intVar("x$it", 0..1) }
        repeat(5) {
            val weights = xs.map { BigInteger.of(random.nextInt(100).toLong()) }
            val half = weights.fold(BigInteger.ZERO) { total, weight -> total + weight } / BigInteger.TWO
            add(IntEquality(LinearSum(xs, weights), IntLiteral(half)))
        }
    }
}
