package io.github.gciatto.ktconstraints.solve.kotlin.math

import io.github.gciatto.ktconstraints.core.Rational
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Dense matrix operations preserve exact entries, shapes and input isolation. */
class RationalMatrixSpec :
    FunSpec({
        test("construction snapshots row-major entries") {
            val entries = MutableList(6) { Rational.of(it + 1) }
            val matrix = RationalMatrix.of(2, 3, entries)
            entries[0] = Rational.ZERO
            matrix[0, 0] shouldBe Rational.ONE
            matrix[1, 2] shouldBe Rational.of(6)
            shouldThrow<IllegalArgumentException> { RationalMatrix.of(2, 2, entries) }
            shouldThrow<IllegalArgumentException> { RationalMatrix.identity(-1) }
            shouldThrow<IndexOutOfBoundsException> { matrix[0, 3] }
            shouldThrow<IndexOutOfBoundsException> { matrix[1, -1] }
        }
        test("transpose products and selection preserve exact entries") {
            val matrix = RationalMatrix.of(2, 3, (1..6).map { Rational.of(it) })
            val transposed = matrix.transpose()
            transposed.rows shouldBe 3
            transposed.columns shouldBe 2
            for (i in 0..1) for (j in 0..2) transposed[j, i] shouldBe matrix[i, j]
            val product = matrix * transposed
            product * listOf(Rational.ONE, Rational.ONE) shouldBe listOf(Rational.of(46), Rational.of(109))
            (matrix * RationalMatrix.identity(3)) * List(3) { Rational.ONE } shouldBe matrix * List(3) { Rational.ONE }
            val selected = matrix.select(listOf(1, 0, 1), listOf(2, 0))
            selected * listOf(Rational.ONE, Rational.ONE) shouldBe listOf(10, 4, 10).map { Rational.of(it) }
            shouldThrow<IllegalArgumentException> { matrix * listOf(Rational.ONE) }
            shouldThrow<IllegalArgumentException> { matrix * matrix }
            shouldThrow<IndexOutOfBoundsException> { matrix.select(listOf(2), listOf(0)) }
        }
        test("empty dimensions retain their shape") {
            val matrix = RationalMatrix.of(0, 3, emptyList())
            matrix.transpose().rows shouldBe 3
            matrix.transpose().columns shouldBe 0
            matrix * List(3) { Rational.ONE } shouldBe emptyList()
            (matrix.transpose() * matrix) * List(3) { Rational.ONE } shouldBe List(3) { Rational.ZERO }
            RationalMatrix.identity(0).rows shouldBe 0
        }
    })
