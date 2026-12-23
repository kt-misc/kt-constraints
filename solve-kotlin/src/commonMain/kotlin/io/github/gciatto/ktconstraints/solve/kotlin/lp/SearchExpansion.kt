package io.github.gciatto.ktconstraints.solve.kotlin.lp

/** Evidence and pending children produced by one isolated worker node. */
internal class SearchExpansion(
    val children: List<BranchAndBound.Node> = emptyList(),
    val incumbent: BranchAndBound.Incumbent? = null,
    val unbounded: Boolean = false,
)
