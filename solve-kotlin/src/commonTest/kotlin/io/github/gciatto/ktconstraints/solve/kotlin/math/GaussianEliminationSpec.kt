package io.github.gciatto.ktconstraints.solve.kotlin.math

import io.github.gciatto.ktconstraints.core.Rational
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Solutions and independent kernel bases satisfy the original exact systems. */
class GaussianEliminationSpec :
    FunSpec({
        listOf(
            SystemCase("nonsingular with row swap", 2, 2, listOf(0, 2, 3, 4), listOf(1, 2), 2, true),
            SystemCase("singular consistent", 2, 2, listOf(1, 2, 2, 4), listOf(3, 6), 1, true),
            SystemCase("singular inconsistent", 2, 2, listOf(1, 2, 2, 4), listOf(3, 7), 1, false),
            SystemCase("wide with skipped pivot column", 2, 4, listOf(0, 1, 2, 3, 0, 2, 4, 6), listOf(1, 2), 1, true),
            SystemCase("tall consistent", 3, 2, listOf(1, 0, 0, 1, 1, 1), listOf(2, 3, 5), 2, true),
            SystemCase("tall inconsistent", 3, 2, listOf(1, 0, 0, 1, 1, 1), listOf(2, 3, 6), 2, false),
            SystemCase("zero", 2, 3, List(6) { 0 }, listOf(0, 0), 0, true),
            SystemCase("no equations", 0, 3, emptyList(), emptyList(), 0, true),
            SystemCase("no variables inconsistent", 1, 0, emptyList(), listOf(1), 0, false),
            SystemCase("empty", 0, 0, emptyList(), emptyList(), 0, true),
        ).forEach { case ->
            test("gaussian/${case.name.replace(' ', '-')}") {
                val matrix = RationalMatrix.of(case.rows, case.columns, case.entries.map { Rational.of(it, 7) })
                val rhs = case.rhs.map { Rational.of(it, 11) }
                val result = GaussianElimination.solve(matrix, rhs)
                (result.particular != null) shouldBe case.consistent
                result.particular?.let { product(matrix, it) shouldBe rhs }
                result.nullSpace.size shouldBe case.columns - case.rank
                result.nullSpace.forEach { product(matrix, it) shouldBe List(case.rows) { Rational.ZERO } }
                // A basis must be independent, not merely a list of vectors in the kernel.
                val basis =
                    RationalMatrix.of(
                        case.columns,
                        result.nullSpace.size,
                        (0 until case.columns).flatMap { i -> result.nullSpace.map { it[i] } },
                    )
                GaussianElimination.solve(basis, List(case.columns) { Rational.ZERO }).nullSpace shouldBe emptyList()
            }
        }
        test("gaussian/right-hand-side-dimensions-are-checked") {
            shouldThrow<IllegalArgumentException> {
                val matrix = RationalMatrix.of(2, 2, listOf(Rational.ONE, Rational.ZERO, Rational.ZERO, Rational.ONE))
                GaussianElimination.solve(matrix, emptyList())
            }
        }
        test("gaussian/arithmetic-exceeds-machine-integers-exactly") {
            val large = Rational.parse("100000000000000000000000000000000000001")
            val matrix = RationalMatrix.of(2, 2, listOf(large, Rational.ONE, Rational.ONE, large))
            val rhs = listOf(large + Rational.ONE, large + Rational.ONE)
            GaussianElimination.solve(matrix, rhs).particular shouldBe listOf(Rational.ONE, Rational.ONE)
        }
    })

private data class SystemCase(
    val name: String,
    val rows: Int,
    val columns: Int,
    val entries: List<Int>,
    val rhs: List<Int>,
    val rank: Int,
    val consistent: Boolean,
)

/** Independently checks solution evidence against the original matrix entries. */
private fun product(
    matrix: RationalMatrix,
    vector: List<Rational>,
): List<Rational> = List(matrix.rows) { i -> (0 until matrix.columns).fold(Rational.ZERO) { sum, j -> sum + matrix[i, j] * vector[j] } }
