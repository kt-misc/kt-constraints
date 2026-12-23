package io.github.gciatto.ktconstraints.solve.spi.algebra

import io.github.gciatto.ktconstraints.core.Rational
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.shouldBe

/** Exact classification of quadratic forms over every column, singular ones included. */
class ConvexitySpec :
    FunSpec({
        data class Case(
            val name: String,
            val upper: Map<Pair<Int, Int>, Long>,
            val expected: Convexity,
            val size: Int = upper.keys.maxOfOrNull { it.second + 1 } ?: 0,
        )

        withTests(
            nameFn = { "convexity/classifies/${it.name}" },
            Case("diagonal-mixed-signs", mapOf((0 to 0) to 1, (1 to 1) to -1), Convexity.INDEFINITE),
            Case("diagonal-explicit-zeros", mapOf((0 to 0) to 0, (1 to 1) to -1), Convexity.CONCAVE),
            Case("diagonal-zero-coupling", mapOf((0 to 0) to 1, (0 to 1) to 0, (1 to 1) to 1), Convexity.STRICTLY_CONVEX),
            Case("zero", emptyMap(), Convexity.LINEAR),
            Case("positive-definite", mapOf((0 to 0) to 6, (0 to 1) to 4, (1 to 1) to 10), Convexity.STRICTLY_CONVEX),
            Case("singular-semidefinite", mapOf((0 to 0) to 1, (0 to 1) to 1, (1 to 1) to 1), Convexity.CONVEX),
            Case("one-sided-diagonal", mapOf((1 to 1) to 1), Convexity.CONVEX),
            Case("zero-diagonal-coupling", mapOf((0 to 1) to 1), Convexity.INDEFINITE),
            Case("dominant-coupling", mapOf((0 to 0) to 1, (0 to 1) to 2, (1 to 1) to 1), Convexity.INDEFINITE),
            Case("negative-definite", mapOf((0 to 0) to -6, (0 to 1) to -4, (1 to 1) to -10), Convexity.STRICTLY_CONCAVE),
            Case("negative-semidefinite", mapOf((0 to 0) to -1, (0 to 1) to -1, (1 to 1) to -1), Convexity.CONCAVE),
            Case(
                "zero-pivot-then-coupling",
                mapOf((0 to 0) to 1, (1 to 2) to 1),
                Convexity.INDEFINITE,
            ),
            Case(
                "three-by-three-semidefinite",
                mapOf((0 to 0) to 2, (0 to 1) to -2, (1 to 1) to 4, (1 to 2) to -2, (2 to 2) to 2),
                Convexity.CONVEX,
            ),
            Case("sparse-indices", mapOf((3 to 3) to 2, (7 to 7) to 1), Convexity.CONVEX),
            Case("unmentioned-column", mapOf((0 to 0) to 1), Convexity.CONVEX, size = 2),
        ) { case ->
            Convexity.of(case.upper.mapValues { Rational.of(it.value) }, case.size) shouldBe case.expected
        }
    })
