package io.github.gciatto.ktconstraints.solve.z3.translation

/** A model value or optimizer bound the rational-only assignment API cannot represent without rounding. */
internal class Z3NonRationalValue(
    numeral: String?,
    cause: Throwable? = null,
) : RuntimeException("Z3 returned an algebraic or other real value that is not an exact rational: $numeral", cause)
