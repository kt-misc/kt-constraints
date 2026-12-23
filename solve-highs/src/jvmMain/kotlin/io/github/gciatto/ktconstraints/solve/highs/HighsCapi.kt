package io.github.gciatto.ktconstraints.solve.highs

import com.sun.jna.Library
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference

/** The stable HiGHS C ABI, whose default builds use 32-bit HighsInt. */
@Suppress("TooManyFunctions") // One method per required C symbol; splitting would scatter the ABI.
internal interface HighsCapi : Library {
    fun create(): Pointer?

    fun destroy(highs: Pointer)

    fun version(): String

    fun setBoolOptionValue(
        highs: Pointer,
        option: String,
        value: Int,
    ): Int

    fun setDoubleOptionValue(
        highs: Pointer,
        option: String,
        value: Double,
    ): Int

    @Suppress("LongParameterList") // Mirrors the C ABI.
    fun passMip(
        highs: Pointer,
        columns: Int,
        rows: Int,
        nonZeros: Int,
        format: Int,
        sense: Int,
        offset: Double,
        cost: DoubleArray,
        lower: DoubleArray,
        upper: DoubleArray,
        rowLower: DoubleArray,
        rowUpper: DoubleArray,
        starts: IntArray,
        indices: IntArray,
        values: DoubleArray,
        integrality: IntArray,
    ): Int

    @Suppress("LongParameterList") // Mirrors the C ABI.
    fun passHessian(
        highs: Pointer,
        dimension: Int,
        nonZeros: Int,
        format: Int,
        starts: IntArray,
        indices: IntArray,
        values: DoubleArray,
    ): Int

    fun run(highs: Pointer): Int

    fun getModelStatus(highs: Pointer): Int

    fun getSolution(
        highs: Pointer,
        columnValues: DoubleArray,
        columnDuals: DoubleArray?,
        rowValues: DoubleArray?,
        rowDuals: DoubleArray?,
    ): Int

    fun getIntInfoValue(
        highs: Pointer,
        info: String,
        value: IntByReference,
    ): Int

    fun getInfinity(highs: Pointer): Double

    fun setCallback(
        highs: Pointer,
        callback: HighsInterruptCallback,
        user: Pointer?,
    ): Int

    fun startCallback(
        highs: Pointer,
        type: Int,
    ): Int
}
