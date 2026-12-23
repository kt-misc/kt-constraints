package io.github.gciatto.ktconstraints.solve.kotlin.lp

/** Evidence from one node, independent of the caller's pool policy. */
internal sealed interface NodeStep {
    /** No improving integer point remains in this node. */
    data object Pruned : NodeStep

    /** Integral feasibility and an improving recession ray have been established. */
    data object Unbounded : NodeStep

    /** An integral relaxation optimum closes the node. */
    data class Leaf(
        val incumbent: BranchAndBound.Incumbent,
    ) : NodeStep

    /** Fractional optimum, its children and an optional checked rounded incumbent. */
    data class Branch(
        val children: List<BranchAndBound.Node>,
        val incumbent: BranchAndBound.Incumbent?,
    ) : NodeStep
}
