# :solve-auto

`AutoBackend`: a solver backend that picks, per model, among other routes. Use it like any other backend:

```kotlin
AutoBackend.load().use { auto -> auto.withSolver { it.solve(model) } }
```

- `AutoBackend.load()` registers the platform bundle and ranks eligible routes by the recorded per-class benchmark
  order. Registration order breaks ties and covers unmeasured classes; unlisted routes remain available after
  measured ones. Floating-point real routes require `SolveOptions.numericTolerance`. See the
  [recorded tables](../documentation/docs/reference/benchmarks.md) and
  [platform bundles](../documentation/docs/reference/solvers-and-routes.md).
  Pass `RankingPolicy.REGISTRATION_ORDER` to retain only registration order, or `RankingPolicy.DEFAULT` for
  general model-feature ranking.
- On the JVM and Native, `loadAutoBackend()` (Java: `AutoBackends.loadAutoBackend()`) does the same on the calling thread, for code
  that cannot suspend; pair it with [`:solve-blocking`](../solve-blocking/README.md).
- `AutoBackend(listOf(...))` chooses among explicitly given routes instead.
- `AutoStrategy.Fallback` (default, route `auto/fallback`) tries ranked routes one at a time under one deadline, moving
  on only after `UNKNOWN` or a failure.
- `AutoStrategy.Race(parallelism = 2)` (route `auto/race`) runs a bounded number of routes at once. The first proof
  wins and cancels the rest; otherwise the best incumbent is returned without claiming optimality.
- `solutions(...)` streams from the best-ranked route that supports enumeration. Sessions opened through
  `withIncrementalSolver` or `createIncrementalSolver()` rank every active snapshot and use the same fallback/race
  strategy, retaining native route sessions where eligible. Session calls accept batch `SolveOptions`.
  `SatisfiabilityStore.of(auto.createIncrementalSolver())` exposes these checks through the store interface.

Results name the answering route and list every skipped or failed one in `metadata.messages`. A model no route can
take is rejected with `UnsupportedModelException`.

Ranking is extensible: implement `RankingHeuristic` and pass `RankingPolicy.DEFAULT.with(heuristic, weight)` to
`AutoBackend.load` or `AutoBackend`. The separate `Heuristics.evidence(PerformanceEvidence)` timing hook remains
experimental; the loader uses a static class-order table.

`./gradlew :solve-auto:jvmBenchmark` runs the benchmark catalogue on every eligible route (see
[benchmarks](https://kt-misc.github.io/kt-constraints/reference/benchmarks/)).
