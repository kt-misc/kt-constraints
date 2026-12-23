package io.github.gciatto.ktconstraints.solve.highs

import com.sun.jna.Callback
import com.sun.jna.Pointer

/** HiGHS' interrupt callback; HighsCallbackDataIn begins with the int user_interrupt. */
internal fun interface HighsInterruptCallback : Callback {
    fun invoke(
        type: Int,
        message: Pointer?,
        output: Pointer?,
        input: Pointer?,
        user: Pointer?,
    )
}
