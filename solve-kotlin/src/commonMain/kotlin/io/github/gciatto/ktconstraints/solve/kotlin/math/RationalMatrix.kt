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
    }
}
