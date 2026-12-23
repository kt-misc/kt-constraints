package io.github.gciatto.ktconstraints.solve.auto

import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.spi.Platform
import io.github.gciatto.ktconstraints.solve.spi.feature.ModelFeatures
import io.github.gciatto.ktconstraints.solve.spi.ranking.RankingHeuristic
import io.github.gciatto.ktconstraints.solve.spi.ranking.RankingPolicy
import io.github.gciatto.ktconstraints.solve.spi.ranking.Score
import io.github.gciatto.ktconstraints.solve.spi.ranking.WeightedHeuristic

/** Class preferences from the recorded route benchmarks; eligibility is checked before scoring. */
internal object BenchmarkRanking : RankingHeuristic {
    override val name: String = "recorded-class-order"

    /** Default loader policy; equal scores retain registration order. */
    val policy: RankingPolicy = RankingPolicy(listOf(WeightedHeuristic(this)))

    override fun score(
        features: ModelFeatures,
        descriptor: SolverDescriptor,
        platform: Platform,
    ): Score? {
        val order = BenchmarkOrder.forPlatform(platform)[features.problemClass] ?: return null
        val position = order.indexOf(descriptor.id).takeIf { it >= 0 } ?: order.size
        return Score(-position.toDouble() / order.size, "2026-12-03 ${features.problemClass}: position $position")
    }
}
