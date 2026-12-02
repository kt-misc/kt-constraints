package io.github.gciatto.ktconstraints.solve.ojalgo

/** Evidence and optional incumbent from one ojAlgo invocation. */
internal class OjAlgoOutcome(
    val status: OjAlgoStatus,
    val values: List<Double>?,
    val detail: String,
)
