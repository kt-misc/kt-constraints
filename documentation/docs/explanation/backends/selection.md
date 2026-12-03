# Automatic solver selection

`AutoBackend` makes three decisions for each model: which registered routes are eligible, how to rank them, and how to execute the ranked candidates. A **route** identifies both an engine and its adapter, such as `cp-sat/direct`. Automatic selection is a deterministic preference policy; it does not predict the fastest route for every instance.

This walkthrough follows `SolverRegistry.rank`, `ModelFeatures`, `Heuristics`, `RankingPolicy`, and the internal `Portfolio` and `AutoSolver`. Use [AutoBackend](auto.md) for the public API overview and [choose a solver](../../how-to/choose-a-solver.md) for tested usage examples. There is no public `Portfolio` or `solveAuto` API.

## 1. Load the platform defaults

`AutoBackend.load()` loads an explicit platform bundle, then builds an immutable registry. It does not scan the classpath for backends.

Registration order breaks ties and covers unmeasured classes. The default loader first applies a per-class order from the [repeated route benchmarks](../../reference/benchmarks.md#repeated-route-selection-2026-12-02).

| Platform | Registration order | Optional additions |
|---|---|---|
| JVM | `cp-sat/direct`, `choco/direct`, `kotlin/direct`, `ojalgo/direct`, `z3/direct`, `scip/or-tools`, `highs/or-tools`, `highs/direct` | If `MINIZINC_EXECUTABLE` is set, appended: `gecode/minizinc`, `chuffed/minizinc`, `cp-sat/minizinc`, `highs/minizinc`, `cbc/minizinc`, in that order |
| JS | `kotlin/direct`, `highs/wasm`, `z3/wasm`; Wasm modules load asynchronously | On Node, Gecode `gecode/minizinc-js-cli` after HiGHS and before Z3 when `MINIZINC_EXECUTABLE` is set |
| Native | `kotlin/direct`, `highs/native`, `z3/native` | If `MINIZINC_EXECUTABLE` is set, appended: the same five MiniZinc routes as the JVM; they start processes on Linux and macOS only |

The default `highs/or-tools` instance has a mandatory 60,000 ms backend limit because OR-Tools cannot interrupt it. Browser Chuffed through MiniZinc requires explicit loading. `AutoBackend.load()` and its blocking counterpart use the recorded per-class heuristic. Eligibility checks in step 3 run before scoring: a preference cannot opt a real model into floating-point solving. Pass `RankingPolicy.REGISTRATION_ORDER` to preserve only the registration order, or `RankingPolicy.DEFAULT` for the general feature heuristics. On JS, a Z3 Wasm module that cannot start is left out instead of failing the load.

Loading happens before a solve. A JS runtime initialization failure can throw before the portfolio exists; fallback does not recover from a failure of `AutoBackend.load()` itself. Availability and support are checked later for each model. Closing `AutoBackend` closes its closeable registered backends and their runtimes.

Sources: [JVM defaults](https://github.com/kt-misc/kt-constraints/blob/develop/solve-auto/src/jvmMain/kotlin/io/github/gciatto/ktconstraints/solve/auto/DefaultBackends.jvm.kt), [JS defaults](https://github.com/kt-misc/kt-constraints/blob/develop/solve-auto/src/jsMain/kotlin/io/github/gciatto/ktconstraints/solve/auto/DefaultBackends.js.kt), [Native defaults](https://github.com/kt-misc/kt-constraints/blob/develop/solve-auto/src/nativeMain/kotlin/io/github/gciatto/ktconstraints/solve/auto/DefaultBackends.native.kt).

## 2. Extract features and classify the model

`ModelFeatures.of(model)` inspects declarations, assertions and the objective. It records Boolean, integer, real and bit-vector use; globals; reification; variable-dependent products; objective shape; variable, constraint and expression-node counts; and the largest absolute visited `IntLiteral`, `LinearSum` coefficient or constant, or integer domain bound. Constants stored only in global-node metadata, such as cumulative durations, demands and capacity, are not included. Integer magnitude is a feature, not a substitute for the backend's intermediate-range checks.

**Reification** means a relation's truth is used inside a Boolean formula. The feature walk treats the outer conjunction spine as ordinary assertions, rather than counting it as reification. Products whose two operands contain variables set the nonlinear flag. The objective is normalized as a polynomial to distinguish absent, linear, quadratic and other nonlinear objectives. Quadratic convexity is checked exactly; the class alone does not establish that a backend can solve the model.

The first matching row determines `problemClass`:

| Priority | Condition | Class |
|---|---|---|
| 1 | Bit-vectors occur | `SMT_BITVECTOR` |
| 2 | Reals, linear rows and a quadratic objective, with integers | `MIXED_INTEGER_QUADRATIC_PROGRAM` |
| 3 | Reals, linear rows and a quadratic objective, without integers | `QUADRATIC_PROGRAM` |
| 4 | Reals occur in a linear model, with integers | `MIXED_INTEGER_PROGRAM` |
| 5 | Reals occur in a linear model, without integers | `LINEAR_PROGRAM` |
| 6 | Reals occur otherwise | `SMT_REAL` |
| 7 | No integers occur | `PURE_BOOLEAN` |
| 8 | A global or reification occurs | `CP_GLOBALS` |
| 9 | Linear rows and a quadratic objective, with binary integers only | `BINARY_QUADRATIC_PROGRAM` |
| 10 | Nonlinear integer products or a nonlinear objective occur | `NONLINEAR_INTEGER` |
| 11 | A linear model whose integer variables all range over `0..1` | `BINARY_PROGRAM` |
| 12 | Otherwise | `LINEAR_INTEGER` |

A model is **linear** (`ModelFeatures.linear`) when it is a conjunction of relations without Boolean logic below the top-level conjunction (or, not, implication, equivalence), reification, globals, bit-vectors or products of variables: the shape simplex-based techniques take directly. For example, a model mixing reals and globals is classified as `SMT_REAL`, but still requires global-constraint support. Classification influences preference; full support inspection decides whether a translation is faithful.

Source: [ModelFeatures](https://github.com/kt-misc/kt-constraints/blob/develop/solve-spi/src/commonMain/kotlin/io/github/gciatto/ktconstraints/solve/spi/feature/ModelFeatures.kt).

## 3. Reject ineligible routes before scoring

First derive required capabilities: always `SATISFACTION`, plus `OPTIMIZATION` for an objective, `INTEGER_ARITHMETIC` for integers, `REAL_ARITHMETIC` for reals, `BITVECTORS` for bit-vectors, and `GLOBAL_CONSTRAINTS` when globals occur, `CONVEX_QP`, `CONVEX_MIQP`, `NONCONVEX_QP` or `NONCONVEX_MIQP` for a quadratic objective over linear relations with reals, by its exact convexity and whether integers occur, and `NONLINEAR_REAL_OBJECTIVES` for any other non-linear real objective. `kotlin/direct` declares `CONVEX_QP` and `CONVEX_MIQP` and optimizes exactly; ojAlgo declares both with explicit `SolveOptions.numericTolerance`. The HiGHS routes declare continuous convex QP with tolerance consent. No bundled route declares nonconvex QP capabilities. When no route takes a model, automatic solving tries an exact linearization of the quadratic objective (binary products, binary times a bounded variable, bounded integer products), with hidden auxiliary variables, and runs the linearized model on the routes that accept it; it never approximates. Models it cannot linearize are rejected before any route runs; a future route would also need to pass availability and whole-model support checks. Add any capabilities explicitly requested from the registry. Enumeration routing adds `ENUMERATION`. Floating-point routes accepting reals require explicit `SolveOptions.numericTolerance`; registration alone does not opt a real model into tolerance-based solving. See [LP/MILP usage](../../how-to/linear-programs.md).

For each registered backend, `SolverRegistry.rank` checks these stages in order and stops at the first failing stage:

| Stage | Check | Rejection reported |
|---|---|---|
| 1 | Descriptor contains every required capability | One `Missing capability: …` message per missing capability, in enum order |
| 2 | `availability()` says the runtime is available | Its availability reason |
| 3 | `support(model, options)` accepts the whole model | The support report's `unsupported` messages |

A decomposition listed by a support report is not a rejection. A high score cannot override missing capabilities, an unavailable runtime or unsupported semantics. Selection does not create a solver, although probes can load libraries or run startup checks. Exceptions thrown during ranking itself are outside the per-attempt execution handler.

`rank` returns a `Selection` with features, ordered candidates and a rejection map keyed by route ID. It can return an empty candidate list. Reading `Selection.best` or calling registry `select` then throws `NoCompatibleBackendException`. Automatic execution instead turns an empty ranking into `UnsupportedModelException` with every route rejection. Both lead with `Selection.diagnosis`: the model's class, then each required capability that no registered backend declares, such as `model needs NONCONVEX_QP, which no registered backend offers (the objective is non-convex quadratic)`. Duplicate IDs are rejected when constructing the registry.

Source: [SolverRegistry](https://github.com/kt-misc/kt-constraints/blob/develop/solve-spi/src/commonMain/kotlin/io/github/gciatto/ktconstraints/solve/spi/registry/SolverRegistry.kt).

## 4. Score the eligible routes

For each candidate, total score is the sum of `weight × score.value` across heuristics with an opinion. A null opinion adds no contribution. Higher totals rank first; equal totals retain registration order. Each contribution retains the heuristic name, weight, raw score and reason, available through `Candidate.contributions` and `Candidate.explanation`.

`RankingPolicy.DEFAULT` uses the following three heuristics with weight **1.0 each**. `Heuristics.lastResort(engines)` is also available for custom policies: it scores the listed engines `-1.0`.

| Heuristic | Exact score |
|---|---|
| `capability-fit` | `-min(0.05 × unused, 0.25)`, where unused is the number of descriptor capabilities outside the model-derived required set |
| `feature-affinity` | The table below, using engine ID and problem class |
| `route-overhead` | `-0.5` if the route string contains `minizinc`; otherwise `0.0` |

This is a specialization preference, not evidence that extra capabilities make a solver slower.

Capability fit uses only the model-derived set, not extra capabilities requested from the registry. Route overhead assigns the same zero to direct, OR-Tools, Wasm and Native routes; it does not model their different startup costs.

For affinity, engine IDs `z3` and `cvc5` count as SMT; `choco`, `cp-sat`, `gecode` and `chuffed` count as CP; `scip`, `highs`, `cbc` and `gurobi` count as MIP. These are ID categories, not additional implemented backends. Unknown engines, including `kotlin`, receive no affinity contribution.

| Problem class | SMT | CP | MIP |
|---|---:|---:|---:|
| `SMT_REAL`, `SMT_BITVECTOR` | +1.0 | -1.0 | -1.0 |
| `LINEAR_PROGRAM`, `MIXED_INTEGER_PROGRAM` | +0.5 | 0.0 | +1.0 |
| `BINARY_PROGRAM`, satisfaction | +0.25 | +1.0 for `cp-sat`, otherwise +0.5 | +0.5 |
| `BINARY_PROGRAM`, optimization | +0.25 | +1.0 for `cp-sat`, otherwise +0.5 | +1.0 |
| `LINEAR_INTEGER`, satisfaction | 0.0 | +0.5 | +0.5 |
| `LINEAR_INTEGER`, optimization | 0.0 | +0.5 | +1.0 |
| `QUADRATIC_PROGRAM`, `MIXED_INTEGER_QUADRATIC_PROGRAM` | +0.5 | -1.0 | +1.0 |
| `BINARY_QUADRATIC_PROGRAM`, `NONLINEAR_INTEGER` | +0.5 | +1.0 | -1.0 |
| `CP_GLOBALS` | +0.25 | +1.0 | -0.5 |
| `PURE_BOOLEAN` | +0.5 | +1.0 for `cp-sat`, otherwise +0.5 | 0.0 |

`RankingPolicy.REGISTRATION_ORDER` has no heuristics: every eligible candidate scores zero. Eligibility checks still apply. Custom `RankingHeuristic` implementations can be added with `with`, removed by name with `without`, or supplied in a replacement `RankingPolicy` as weighted entries. They change preference, not eligibility.

The experimental `PerformanceEvidence` hook returns expected milliseconds for a problem class, route ID and model features, or null when unknown. `Heuristics.evidence` converts a known time to `-log10(1 + expectedMillis) / 3.0`, multiplied by its policy weight. `PerformanceEvidence.NONE` always returns null. No timing dataset or evidence heuristic is part of `RankingPolicy.DEFAULT`. The loader instead uses a separate recorded class-order heuristic, with no interpolation or runtime timing collection.

Sources: [Heuristics](https://github.com/kt-misc/kt-constraints/blob/develop/solve-spi/src/commonMain/kotlin/io/github/gciatto/ktconstraints/solve/spi/ranking/Heuristics.kt), [RankingPolicy](https://github.com/kt-misc/kt-constraints/blob/develop/solve-spi/src/commonMain/kotlin/io/github/gciatto/ktconstraints/solve/spi/ranking/RankingPolicy.kt), [PerformanceEvidence](https://github.com/kt-misc/kt-constraints/blob/develop/solve-spi/src/commonMain/kotlin/io/github/gciatto/ktconstraints/solve/spi/ranking/PerformanceEvidence.kt).

For example, in a linear integer optimization model SCIP has one unused capability, globals,
so its capability-fit score is −0.05. Each additional unused capability subtracts another 0.05,
up to the 0.25 cap; this accounts for the −0.10 and −0.25 entries in the worked scores below.

## 5. Execute under one shared deadline

Each solve starts a monotonic deadline before ranking. A null timeout is unlimited; otherwise remaining whole milliseconds are rounded down and clamped at zero. Before starting each attempt, execution checks that the budget remains and passes the remaining time through `SolveOptions.timeoutMillis`. Ranking and earlier attempts therefore consume the same budget. This is budget propagation to the backends, not a separate mechanism that can forcibly interrupt every engine.

Each attempt creates a fresh solver and closes it after solving. Ordinary execution exceptions become diagnostics. Coroutine `CancellationException` propagates to the caller rather than triggering another attempt.

| Strategy | Next attempt | Return condition |
|---|---|---|
| `Fallback` | Start the next ranked route after `UNKNOWN` or an execution exception, while budget remains | First non-`UNKNOWN` result, even a merely feasible optimization result |
| `Race(parallelism)` | Start up to the positive parallelism limit (default 2); refill a slot when an attempt ends without a decisive result, while budget remains | First decisive result; otherwise best feasible optimization incumbent after active attempts finish |

Race uses concurrent coroutines. It treats `OPTIMAL`, `INFEASIBLE`, `UNBOUNDED` and `INFEASIBLE_OR_UNBOUNDED` as decisive, and `FEASIBLE` as decisive only for a satisfaction model. The ambiguous infeasible-or-unbounded status remains ambiguous in the returned result. A **proof** here means the answering backend's own status/evidence, not a new certificate constructed by the automatic backend.

For optimization, `FEASIBLE` is retained as an incumbent while racing continues. Objective values choose the larger incumbent for maximization or the smaller for minimization; equal values keep the current incumbent. The first feasible candidate initializes the incumbent; a candidate missing an objective value cannot replace an incumbent that has one. The race cancels other jobs after a decisive answer, while actual engine interruption follows each route's contract. In particular, OR-Tools HiGHS may keep running until its own limit.

Fallback does not continue searching for optimality after returning a feasible incumbent. Neither strategy combines bounds, treats timeouts as infeasibility, or turns agreement among failures into proof.

Source: [Portfolio](https://github.com/kt-misc/kt-constraints/blob/develop/solve-auto/src/commonMain/kotlin/io/github/gciatto/ktconstraints/solve/auto/Portfolio.kt) and [Deadline](https://github.com/kt-misc/kt-constraints/blob/develop/solve-auto/src/commonMain/kotlin/io/github/gciatto/ktconstraints/solve/auto/Deadline.kt).

## 6. Route enumeration to one backend

`AutoSolver.solutions` repeats ranking with `ENUMERATION` required and selects the highest-ranked eligible route. It creates that solver and wraps its stream so closing the stream also closes the solver. Closing the automatic solver closes its owned streams.

Enumeration does not use fallback or racing, even when `AutoStrategy.Race` was selected. There is no stream merging or retry after an enumeration failure. If no enumerator is eligible, it throws `UnsupportedModelException`. Sessions are routed the same way: `openSession` ranks the routes that declare incremental assertions and opens the session on the best one, without fallback, racing or retry.

Source: [AutoSolver](https://github.com/kt-misc/kt-constraints/blob/develop/solve-auto/src/commonMain/kotlin/io/github/gciatto/ktconstraints/solve/auto/AutoSolver.kt).

## 7. Read the result and diagnostics

An answering result keeps its route descriptor, status, termination reason, assignment, objective and statistics. `metadata.messages` keeps its own messages, then adds accumulated route rejections and failed/unknown attempts, followed by `auto: answered by …`.

Rejections have the form `route-id rejected: reasons`; execution failures use `route-id failed: reason`; unknown attempts use `route-id: UNKNOWN (terminationReason)`. These messages describe observed attempts, not a full ranking trace or a log of every canceled loser. Inspect `registry.rank` for score explanations.

If eligible attempts produce no answer, the result is `UNKNOWN`, without an assignment, from `auto/fallback` or `auto/race`. Its termination reason is `TIMEOUT` when the shared deadline has expired, otherwise `COMPLETED`; messages end with `auto: no backend answered`. An exhausted list of failures can therefore give `UNKNOWN` with `COMPLETED`, which does not prove the model infeasible. If a race returns an incumbent instead, it retains that candidate's termination reason.

Distinguish this from no eligible routes, which throws `UnsupportedModelException`, and from runtime loading, ranking or caller cancellation failures, which can propagate as exceptions. See [results and statuses](../../reference/results-and-statuses.md).

## Worked JVM examples

With default options, floating-point real routes remain ineligible. With the default loader policy, the measured
`LINEAR_INTEGER` order sends the small integer optimization in `AutoBackendJvmSpec` to Kotlin; a real LP without
tolerance also reaches Kotlin. Giving a numeric tolerance can instead send an LP to ojAlgo, as the measured LP
order prefers it. A convex MIQP without tolerance still goes to the exact Kotlin route.

Calling `registry.rank` directly still defaults to the general feature policy, `RankingPolicy.DEFAULT`. The spec
checks that this policy prefers SCIP for the small linear integer optimization, CP-SAT for three all-different
integers, and Z3 for a strict real inequality. These feature scores and their registration-order tie breaks are
independent of the loader's recorded class preferences. Passing `RankingPolicy.REGISTRATION_ORDER` explicitly to
the loader retains the global order and sends that integer optimization to CP-SAT.

## Recorded per-class selection

The internal `BenchmarkOrder` stores measured orders for JVM, Node and Linux Native. `BenchmarkRanking` scores
an eligible route at position `i` in a class list of length `n` as `-i/n`; an unlisted route scores `-1`.
Unmeasured classes and platforms receive no opinion, preserving registration order. Unlisted routes remain
available after listed ones. Browser selection retains registration order because this run measured Node only.

The [2026-12-02 measurements](../../reference/benchmarks.md#repeated-route-selection-2026-12-02) record the exact
aggregation, solved counts and class orders. Routes that solved every measured eligible instance precede those
that failed or timed out. Within those groups, median times determine preference; differences within 10% keep
the preceding global registration order. A class preference describes the measured families, not every possible
model in that class. In particular, bit-vector coverage is small and pure Boolean and nonlinear integer classes
remain unmeasured. MiniZinc and Native HiGHS were unavailable in this run and receive no new measured preference.

Floating-point routes are rejected without `SolveOptions.numericTolerance` on real models. The exact Kotlin
route remains eligible for LP, MILP, convex QP and convex MIQP without that option, regardless of its table position.
Registry calls still default to `RankingPolicy.DEFAULT`; the recorded policy is the default of the platform loaders.

Closing an automatic solver cancels its active batch jobs and closes owned streams and sessions. Fallback
checks coroutine cancellation before starting another route; a cancellation is propagated to the caller rather
than recorded as a failed backend. Both fallback and race share the request's remaining deadline. The running
interruption contracts cover both strategies. See
[route guarantees](../../how-to/limits-and-cancellation.md#route-guarantees).
