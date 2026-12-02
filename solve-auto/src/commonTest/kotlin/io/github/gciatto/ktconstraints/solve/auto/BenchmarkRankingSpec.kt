package io.github.gciatto.ktconstraints.solve.auto

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.NumericTolerance
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverCapability
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.kotlin.KotlinBackend
import io.github.gciatto.ktconstraints.solve.result.SolveResult
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.spi.Platform
import io.github.gciatto.ktconstraints.solve.spi.Runtime
import io.github.gciatto.ktconstraints.solve.spi.SolverBackend
import io.github.gciatto.ktconstraints.solve.spi.feature.ModelFeatures
import io.github.gciatto.ktconstraints.solve.spi.ranking.RankingPolicy
import io.github.gciatto.ktconstraints.solve.spi.registry.SolverRegistry
import io.github.gciatto.ktconstraints.solve.spi.withSolver
import io.github.gciatto.ktconstraints.test.solve.benchmark.BenchmarkCatalogue
import io.github.gciatto.ktconstraints.test.solve.benchmark.LinearCatalogue
import io.github.gciatto.ktconstraints.test.solve.benchmark.QuadraticCatalogue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Recorded class preferences rank eligible routes without removing fallback routes. */
class BenchmarkRankingSpec :
    FunSpec({
        for (runtime in listOf(Runtime.JVM, Runtime.NODE, Runtime.NATIVE)) {
            test("benchmark-ranking/$runtime/table-orders-representative-models") {
                val platform = Platform(runtime, "linux")
                val representatives =
                    (
                        BenchmarkCatalogue.builders() + LinearCatalogue.builders() + QuadraticCatalogue.builders()
                    ).map { it() }.associateBy { ModelFeatures.of(it.model).problemClass }
                val table = BenchmarkOrder.forPlatform(platform)
                table.keys shouldBe representatives.keys
                for ((problemClass, order) in table) {
                    order.isNotEmpty() shouldBe true
                    val model = representatives.getValue(problemClass).model
                    val backends =
                        (listOf("unlisted/direct") + order.reversed()).map { id ->
                            object : SolverBackend by KotlinBackend() {
                                override val descriptor =
                                    SolverDescriptor(
                                        id.substringBefore('/'),
                                        id.substringAfter('/'),
                                        SolverCapability.entries.toSet() - SolverCapability.FLOATING_POINT_REALS,
                                    )
                            }
                        }
                    val ranked =
                        SolverRegistry.of(backends).rank(
                            model,
                            SolveOptions(numericTolerance = NumericTolerance()),
                            policy = BenchmarkRanking.policy,
                            platform = platform,
                        )
                    ranked.candidates.map { it.backend.descriptor.id } shouldBe order + "unlisted/direct"
                }
            }
            test("benchmark-ranking/$runtime/unmeasured-class-keeps-registration-order") {
                val model = ConstraintModel.of { boolVar("b") }
                val platform = Platform(runtime, "linux")
                BenchmarkOrder.forPlatform(platform).containsKey(ModelFeatures.of(model).problemClass) shouldBe false
                val backends =
                    listOf("second", "first").map { name ->
                        object : SolverBackend by KotlinBackend() {
                            override val descriptor = SolverDescriptor(name, "direct", SolverCapability.entries.toSet())
                        }
                    }
                SolverRegistry
                    .of(backends)
                    .rank(model, policy = BenchmarkRanking.policy, platform = platform)
                    .candidates
                    .map { it.backend.descriptor.id } shouldBe listOf("second/direct", "first/direct")
                BenchmarkRanking.score(ModelFeatures.of(model), backends.first().descriptor, platform) shouldBe null
            }
        }
        test("benchmark-ranking/default-loader-uses-the-recorded-policy")
            .config(enabled = benchmarkEnvironment("KT_CONSTRAINTS_ROUTE_BENCHMARK") == null) {
                val representatives =
                    (
                        BenchmarkCatalogue.builders() + LinearCatalogue.builders() + QuadraticCatalogue.builders()
                    ).map { it() }.associateBy { ModelFeatures.of(it.model).problemClass }
                val platform = Platform.current()
                val options = SolveOptions(timeoutMillis = 10_000, numericTolerance = NumericTolerance())
                AutoBackend.load().use { auto ->
                    for (problemClass in BenchmarkOrder.forPlatform(platform).keys) {
                        val model = representatives.getValue(problemClass).model
                        val expected =
                            auto.registry
                                .rank(model, options, policy = BenchmarkRanking.policy)
                                .best.backend.descriptor.id
                        auto.withSolver { it.solve(model, options) }.descriptor.id shouldBe expected
                    }
                }
            }
        test("benchmark-ranking/browser-has-no-measured-preference") {
            val platform = Platform(Runtime.BROWSER, "browser")
            BenchmarkOrder.forPlatform(platform) shouldBe emptyMap()
            val features = ModelFeatures.of(LinearCatalogue.plantedLp(2, 1).model)
            BenchmarkRanking.score(features, KotlinBackend().descriptor, platform) shouldBe null
        }
        test("benchmark-ranking/unlisted-route-still-runs-after-listed-route-fails") {
            val log = AutoLog()
            val listed =
                ScriptedBackend("kotlin", 0, log) { _, descriptor, _ ->
                    SolveResult(SolveStatus.UNKNOWN, null, descriptor)
                }
            val unlisted =
                object : SolverBackend by KotlinBackend() {
                    override val descriptor = SolverDescriptor("unlisted", "direct", KotlinBackend().descriptor.capabilities)
                }
            val model = BenchmarkCatalogue.integerProgram(3).model
            val result =
                AutoBackend(
                    listOf(unlisted, listed),
                    policy = BenchmarkRanking.policy,
                    platform = Platform(Runtime.JVM, "linux"),
                ).use { it.withSolver { solver -> solver.solve(model) } }
            result.status shouldBe SolveStatus.OPTIMAL
            log.created shouldBe listOf("kotlin")
        }
        test("benchmark-ranking/registration-policy-remains-available") {
            RankingPolicy.REGISTRATION_ORDER.heuristics shouldBe emptyList()
        }
    })
