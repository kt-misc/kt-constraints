package io.github.gciatto.ktconstraints.solve.kotlin.math

import io.github.gciatto.ktconstraints.core.Rational
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Dense matrix construction and indexing preserve exact entries, shapes and input isolation. */
class RationalMatrixSpec :
    FunSpec({
        test("construction snapshots row-major entries") {
            val entries = MutableList(6) { Rational.of(it + 1) }
            val matrix = RationalMatrix.of(2, 3, entries)
            entries[0] = Rational.ZERO
            matrix[0, 0] shouldBe Rational.ONE
            matrix[1, 2] shouldBe Rational.of(6)
            shouldThrow<IllegalArgumentException> { RationalMatrix.of(2, 2, entries) }
            shouldThrow<IllegalArgumentException> { RationalMatrix.of(-1, 0, emptyList()) }
            shouldThrow<IndexOutOfBoundsException> { matrix[0, 3] }
            shouldThrow<IndexOutOfBoundsException> { matrix[1, -1] }
        }
        test("empty dimensions retain their shape") {
            val matrix = RationalMatrix.of(0, 3, emptyList())
            matrix.rows shouldBe 0
            matrix.columns shouldBe 3
            val noColumns = RationalMatrix.of(3, 0, emptyList())
            noColumns.rows shouldBe 3
            noColumns.columns shouldBe 0
            shouldThrow<IndexOutOfBoundsException> { matrix[0, 0] }
            shouldThrow<IndexOutOfBoundsException> { noColumns[0, 0] }
        }
    })
