package io.github.gciatto.ktconstraints.solve.kotlin.lp

/** Removes the best-bound node, retaining insertion order for ties. */
internal fun MutableList<BranchAndBound.Node>.removeBestBound(): BranchAndBound.Node =
    // shortcut: scan the pool; replace with a heap when large-tree measurements justify it.
    removeAt(indices.maxBy { this[it].bound ?: DeltaRational.ZERO })
