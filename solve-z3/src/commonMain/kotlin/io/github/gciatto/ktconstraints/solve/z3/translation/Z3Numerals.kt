package io.github.gciatto.ktconstraints.solve.z3.translation
import io.github.gciatto.ktconstraints.core.Rational

/** Reads a Z3 real numeral (`p` or `p/q`); anything else, such as an algebraic number, fails instead of being rounded. */
internal fun exactRational(numeral: String?): Rational =
    try {
        Rational.parse(requireNotNull(numeral) { "Z3 returned no real numeral" })
    } catch (problem: IllegalArgumentException) {
        throw Z3NonRationalValue(numeral, problem)
    }
