package io.github.gciatto.ktconstraints.solve.kotlin.math

import io.github.gciatto.ktconstraints.core.Rational

/** Immutable dense row-major matrix of exact rational entries, including empty rectangular shapes. */
internal class RationalMatrix private constructor(
    val rows: Int,
    val columns: Int,
    private val entries: List<Rational>,
) {
    operator fun get(
        row: Int,
        column: Int,
    ): Rational {
        if (row !in 0 until rows || column !in 0 until columns) throw IndexOutOfBoundsException("Matrix index ($row, $column)")
        return entries[row * columns + column]
    }

    fun transpose(): RationalMatrix = of(columns, rows, (0 until columns).flatMap { j -> List(rows) { i -> this[i, j] } })

    operator fun times(vector: List<Rational>): List<Rational> {
        require(vector.size == columns) { "Matrix and vector dimensions differ" }
        return List(rows) { i -> (0 until columns).fold(Rational.ZERO) { sum, j -> sum + this[i, j] * vector[j] } }
    }

    operator fun times(other: RationalMatrix): RationalMatrix {
        require(columns == other.rows) { "Matrix product dimensions differ" }
        return of(
            rows,
            other.columns,
            (0 until rows).flatMap { i ->
                List(other.columns) { j -> (0 until columns).fold(Rational.ZERO) { sum, k -> sum + this[i, k] * other[k, j] } }
            },
        )
    }

    /** Selects rows and columns in the supplied order, permitting repeated indices. */
    fun select(
        rowIndices: List<Int>,
        columnIndices: List<Int>,
    ): RationalMatrix {
        if (rowIndices.any { it !in 0 until rows } || columnIndices.any { it !in 0 until columns }) {
            throw IndexOutOfBoundsException("Matrix selection index")
        }
        return of(rowIndices.size, columnIndices.size, rowIndices.flatMap { i -> columnIndices.map { j -> this[i, j] } })
    }

    companion object {
        /** Snapshots [entries] after checking the row-major shape. */
        fun of(
            rows: Int,
            columns: Int,
            entries: List<Rational>,
        ): RationalMatrix {
            require(rows >= 0 && columns >= 0 && rows.toLong() * columns == entries.size.toLong()) { "Invalid matrix shape" }
            return RationalMatrix(rows, columns, entries.toList())
        }

        fun identity(size: Int): RationalMatrix {
            require(size >= 0 && size.toLong() * size <= Int.MAX_VALUE) { "Invalid identity size" }
            return of(size, size, List(size * size) { if (it / size == it % size) Rational.ONE else Rational.ZERO })
        }
    }
}
