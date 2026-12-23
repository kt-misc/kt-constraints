package io.github.gciatto.ktconstraints.test.solve

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.ConstraintSolver
import io.github.gciatto.ktconstraints.solve.NumericTolerance
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.spi.exception.UnsupportedModelException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.funSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.shouldBe

/**
 * Shared contracts for routes that optimize convex quadratic objectives over linear relations. Exact routes (no
 * [tolerance]) must reach every known optimum exactly; floating-point routes must match within a relative `1e-6`, and
 * the reported objective must equal the objective of the returned values exactly. Routes without mixed-integer or
 * non-convex quadratic optimization pass `mixedInteger = false` or `nonconvex = false` and must reject those models.
 */
fun quadraticProgrammingContract(
    tolerance: NumericTolerance? = null,
    mixedInteger: Boolean = true,
    nonconvex: Boolean = false,
    create: () -> ConstraintSolver,
) = funSpec {
    val options = if (tolerance == null) SolveOptions.DEFAULT else SolveOptions(numericTolerance = tolerance)
    if (mixedInteger) {
        include(interruptionContract(family = "miqp", options = options, model = { interruptionModel("miqp") }, create = create))
    }
    withTests(nameFn = { "quadratic-contract/${it.name}" }, QUADRATIC_CASES) { case ->
        val model = ConstraintModel.of(case.build)
        val unsupported = (!mixedInteger && case.name.startsWith("miqp/")) || (!nonconvex && case.name.startsWith("nonconvex/"))
        if (unsupported) {
            create().use { solver -> shouldThrow<UnsupportedModelException> { solver.solve(model, options) } }
            return@withTests
        }
        val result = create().use { it.solve(model, options) }
        result.status shouldBe case.status
        if (case.status == SolveStatus.OPTIMAL) {
            val value = requireNotNull(result.realObjectiveValue)
            val optimum = requireNotNull(case.optimum)
            if (tolerance == null) value shouldBe optimum else (absolute(value - optimum) <= relative(optimum)) shouldBe true
        }
        if (tolerance == null) validate(model, result) else validateObjective(model, result)
    }
    if (tolerance == null) {
        test("quadratic-contract/unbounded-along-the-hessian-kernel") {
            val model =
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    minimize(x.square() - y * 2)
                }
            create().use { it.solve(model) }.status shouldBe SolveStatus.UNBOUNDED
        }
    }
    test("quadratic-contract/strict-inequalities-are-rejected") {
        val model =
            ConstraintModel.of {
                val x = realVar("x")
                add(x gt 1)
                minimize(x.square())
            }
        create().use { solver -> shouldThrow<UnsupportedModelException> { solver.solve(model, options) } }
    }
}

private fun r(
    numerator: Long,
    denominator: Long = 1,
) = Rational.of(numerator, denominator)

/** Small quadratic programs whose optima are known exactly. */
val QUADRATIC_CASES: List<LinearCase> =
    listOf(
        LinearCase("qp/shifted-square", SolveStatus.OPTIMAL, r(0)) {
            val x = realVar("x")
            minimize((x - 3).square())
        },
        LinearCase("qp/active-bound", SolveStatus.OPTIMAL, r(4)) {
            val x = realVar("x")
            add(x ge 2)
            minimize(x.square())
        },
        LinearCase("qp/equality", SolveStatus.OPTIMAL, r(1, 2)) {
            // x = y = 1/2.
            val x = realVar("x")
            val y = realVar("y")
            add((x + y) eq 1)
            minimize(x.square() + y.square())
        },
        LinearCase("qp/concave-maximum", SolveStatus.OPTIMAL, r(9, 2)) {
            // The unconstrained maximum (1, -2) violates x + y <= -2; the projection onto it loses 1/2.
            val x = realVar("x")
            val y = realVar("y")
            add((x + y) le -2)
            maximize(-(x - 1).square() - (y + 2).square() + 5)
        },
        LinearCase("qp/singular-hessian", SolveStatus.OPTIMAL, r(0)) {
            // Every point with x = 0 and y = 1 is optimal along the flat direction of (x + y - 1)².
            val x = realVar("x")
            val y = realVar("y")
            add(x ge 0)
            add(y le 5)
            minimize((x + y - 1).square() + x)
        },
        LinearCase("qp/redundant-active-rows", SolveStatus.OPTIMAL, r(2)) {
            // Three rows meet at the optimum (1, 1).
            val x = realVar("x")
            val y = realVar("y")
            add(x ge 1)
            add(y ge 1)
            add((x + y) ge 2)
            minimize(x.square() + y.square())
        },
        LinearCase("qp/infeasible", SolveStatus.INFEASIBLE) {
            val x = realVar("x")
            add(x ge 1)
            add(x le 0)
            minimize(x.square())
        },
        LinearCase("miqp/rounded-square", SolveStatus.OPTIMAL, r(4, 25)) {
            // min (z - 12/5)² over integers: z = 2.
            val z = intVar("z", 0..10)
            val x = realVar("x")
            add(x eq z)
            minimize((x - r(12, 5)).square())
        },
        LinearCase("miqp/coupled-continuous-column", SolveStatus.OPTIMAL, r(33, 100)) {
            val x = realVar("x")
            val y = realVar("y")
            val z = realVar("z")
            add(x eq intVar("ix", 0..3))
            add(y eq intVar("iy", 0..3))
            add((x + y + z) eq r(5, 2))
            add(z ge 0)
            minimize((x - r(6, 5)).square() + (y - r(6, 5)).square() + z.square())
        },
        LinearCase("miqp/integer-infeasible", SolveStatus.INFEASIBLE) {
            val x = realVar("x")
            add(x eq intVar("ix", 0..2))
            add(x eq r(1, 2))
            minimize(x.square())
        },
        LinearCase("miqp/concave-maximum", SolveStatus.OPTIMAL, r(121, 25)) {
            val x = realVar("x")
            add(x eq intVar("ix", 0..5))
            maximize(-(x - r(12, 5)).square() + 5)
        },
        LinearCase("miqp/unbounded-kernel", SolveStatus.UNBOUNDED) {
            val x = realVar("x")
            val y = realVar("y")
            add(x eq intVar("ix", 0..2))
            add(x ge r(1, 2))
            minimize(x.square() - y)
        },
        LinearCase("miqp/unbounded-relaxation-without-integer-point", SolveStatus.INFEASIBLE) {
            val x = realVar("x")
            val y = realVar("y")
            add(x eq intVar("ix", 0..2))
            add(x eq r(1, 2))
            minimize(x.square() - y)
        },
        LinearCase("nonconvex/saddle", SolveStatus.OPTIMAL, r(-1)) {
            val x = realVar("x")
            val y = realVar("y")
            listOf(x, y).forEach {
                add(it ge -1)
                add(it le 1)
            }
            minimize(x * y)
        },
    )
