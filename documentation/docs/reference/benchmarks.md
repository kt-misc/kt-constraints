# Benchmarks

Benchmarks are manual and never part of `check`. They record raw observations: there are no regression
thresholds until several reproducible baselines exist.

## Run measurements

JVM: the route catalogue, store operations, MiniZinc phases and pure-Kotlin families have separate tasks.

```sh
./gradlew :solve-auto:jvmBenchmark
./gradlew :solve-choco:storeBenchmark :solve-z3:jvmStoreBenchmark
MINIZINC_EXECUTABLE=/path/to/minizinc ./gradlew :solve-minizinc:jvmBenchmark
./gradlew :solve-kotlin:jvmFamilyBenchmark
KT_CONSTRAINTS_PLATFORM_BENCHMARK=1 ./gradlew :solve-kotlin:jvmTest -i
KT_CONSTRAINTS_ROUTE_BENCHMARK=1 ./gradlew :solve-auto:jvmTest --rerun -i
```

Node: `-i` makes Kotlin/JS print the measurement rows.

```sh
KT_CONSTRAINTS_PLATFORM_BENCHMARK=1 ./gradlew :solve-kotlin:jsNodeTest -i
KT_CONSTRAINTS_ROUTE_BENCHMARK=1 ./gradlew :solve-auto:jsNodeTest -i
```

Native on Linux x64: build release test executables first, then run them with the benchmark
environment. Default debug test binaries are unoptimized; use release binaries for comparisons.

```sh
./gradlew :solve-kotlin:linkReleaseTestLinuxX64 :solve-auto:linkReleaseTestLinuxX64 :solve-z3:extractZ3Native
KT_CONSTRAINTS_PLATFORM_BENCHMARK=1 solve-kotlin/build/bin/linuxX64/releaseTest/test.kexe
KT_CONSTRAINTS_ROUTE_BENCHMARK=1 KT_CONSTRAINTS_Z3_LIBRARY=solve-z3/build/z3-native/linuxX64/libz3.so solve-auto/build/bin/linuxX64/releaseTest/test.kexe
```

Provision the Z3 shared library before the Native route run; the path above is the repository’s
provisioned test-library location. Platform rows start with `BENCH,`; route rows start with
`ROUTE,` and include each route’s position in the eligible registration order, before per-class scoring (runs before
2026-11-25 recorded the general feature-policy rank instead). The last column is `repeats`, added on 2026-12-02;
older rows omit it. Route benchmarks cover the bundled routes, `kotlin/direct`
included; set `MINIZINC_EXECUTABLE` to add the MiniZinc routes on the JVM, Node and Native.

| Route benchmark variable | Default | Meaning |
|---|---|---|
| `KT_CONSTRAINTS_ROUTE_BENCHMARK_SCALES` | `1 2 3` | Instance scales |
| `KT_CONSTRAINTS_ROUTE_BENCHMARK_SEEDS` | `3` | Seeds per scale |
| `KT_CONSTRAINTS_ROUTE_BENCHMARK_REPEATS` | `1` | Fresh solves per seed; seed time is their median; all repeats must answer |
| `KT_CONSTRAINTS_ROUTE_BENCHMARK_TIMEOUT` | `10000` | Milliseconds per solve |
| `KT_CONSTRAINTS_ROUTE_BENCHMARK_FAMILIES` | `catalogue linear` | `catalogue` (CP/SAT), `linear` (LP/MILP), `quadratic` (QP/MIQP), or a space-separated combination |
| `KT_CONSTRAINTS_ROUTE_BENCHMARK_ROUTES` | all | Route ids to measure, such as `kotlin/direct` |

A route that runs more than 2 s past its timeout prints a `ROUTE-OVERRUN,` row. Set `KT_CONSTRAINTS_HIGHS_LIBRARY` to
include the HiGHS route on Native.

The family benchmark uses `BENCHMARK_SCALES`, `BENCHMARK_SEEDS` and `BENCHMARK_FAMILIES`.

`jvmBenchmark` prints CSV, and writes it to the file named by `BENCHMARK_CSV` when that is set. `BENCHMARK_SCALE`
(default 1) grows sizes. Each family's known answer comes from a closed form, dynamic programming or
enumeration, and CP-SAT and Z3 reproduce it in `BenchmarkCatalogueSpec`, so the `correct` column is trustworthy.
The columns are:
- `build_ms`: model construction;
- `support_ms`: the route's support check, which runs its translation;
- `cold_ms`: the first solve on a fresh solver (after `backend.createSolver()`);
- `warm_ms`: a second solve on the same solver.

For `auto` rows, `cold_ms` covers ranking plus a run of the fallback automatic backend, and the route after `auto:` is the one
that answered. Comparing `auto` with the chosen route's `cold_ms` shows the selection overhead: about 10-15 ms here.

Randomly generated families (knapsack, assignment, integer program, single-machine scheduling) take a seed; seed 0
keeps the original instances, and `BenchmarkCatalogueSpec` confirms seed 1 too. Compare encodings over several seeds:
a single instance's search path can swing by 2-3x between equivalent encodings.

The `kotlin/direct` route is measured too, and `AutoBackend.load()` registers it at the position these measurements earn; its observations and the
optimisations they drove are in [the pure-Kotlin solver](../explanation/pure-kotlin-solver.md). Known answers come from closed forms or
dynamic programming, never from enumerating permutations or grids, so large scales stay within memory.

The current catalogue also includes single-machine scheduling. The older baseline below records the families present in that run. The route benchmark includes backend creation in its fresh-solver time; its numbers therefore have a different timing boundary from `cold_ms`. No browser timings are recorded here.

## Baseline observation (2026-11-21, scale 1, 30 s timeout)

Host: 16 logical CPUs, Intel(R) Xeon(R) Gold 6226R CPU @ 2.90GHz, openjdk version "21.0.13.1" 2026-11-17. One run, so expect noise.

```text
family           size  class           route               status      objective  correct  build_ms  support_ms  cold_ms  warm_ms
n-queens         8     CP_GLOBALS      cp-sat/direct       FEASIBLE               true     22.11     0.84        53.95    16.55
n-queens         8     CP_GLOBALS      choco/direct        FEASIBLE               true     22.11     0.66        40.83    13.96
n-queens         8     CP_GLOBALS      z3/direct           FEASIBLE               true     22.11     0.20        34.98    18.09
n-queens         8     CP_GLOBALS      scip/or-tools       FEASIBLE               true     22.11     3.91        67.12    56.37
n-queens         8     CP_GLOBALS      highs/or-tools      FEASIBLE               true     22.11     2.48        74.99    76.83
n-queens         8     CP_GLOBALS      auto:cp-sat/direct  FEASIBLE               true     22.11     0.00        30.94    30.94
graph-coloring   7     CP_GLOBALS      cp-sat/direct       OPTIMAL     2          true     1.61      0.11        14.60    7.09
graph-coloring   7     CP_GLOBALS      choco/direct        OPTIMAL     2          true     1.61      0.06        10.26    2.90
graph-coloring   7     CP_GLOBALS      z3/direct           OPTIMAL     2          true     1.61      0.04        15.60    14.41
graph-coloring   7     CP_GLOBALS      scip/or-tools       OPTIMAL     2          true     1.61      0.32        10.98    9.83
graph-coloring   7     CP_GLOBALS      highs/or-tools      OPTIMAL     2          true     1.61      0.19        14.32    14.95
graph-coloring   7     CP_GLOBALS      auto:cp-sat/direct  OPTIMAL     2          true     1.61      0.00        23.13    23.13
pigeonhole       5     CP_GLOBALS      cp-sat/direct       INFEASIBLE             true     0.71      0.02        3.45     0.70
pigeonhole       5     CP_GLOBALS      choco/direct        INFEASIBLE             true     0.71      0.02        6.64     0.50
pigeonhole       5     CP_GLOBALS      z3/direct           INFEASIBLE             true     0.71      0.05        24.96    18.27
pigeonhole       5     CP_GLOBALS      scip/or-tools       INFEASIBLE             true     0.71      0.35        22.87    23.69
pigeonhole       5     CP_GLOBALS      highs/or-tools      INFEASIBLE             true     0.71      0.30        232.18   225.29
pigeonhole       5     CP_GLOBALS      auto:cp-sat/direct  INFEASIBLE             true     0.71      0.00        12.72    12.72
knapsack         10    LINEAR_INTEGER  scip/or-tools       OPTIMAL     98         true     4.52      0.08        4.49     3.75
knapsack         10    LINEAR_INTEGER  highs/or-tools      OPTIMAL     98         true     4.52      0.07        8.43     9.97
knapsack         10    LINEAR_INTEGER  cp-sat/direct       OPTIMAL     98         true     4.52      0.08        3.37     3.39
knapsack         10    LINEAR_INTEGER  choco/direct        OPTIMAL     98         true     4.52      0.05        12.44    5.90
knapsack         10    LINEAR_INTEGER  z3/direct           OPTIMAL     98         true     4.52      0.03        19.13    18.51
knapsack         10    LINEAR_INTEGER  auto:scip/or-tools  OPTIMAL     98         true     4.52      0.00        16.30    16.30
assignment       5     CP_GLOBALS      cp-sat/direct       OPTIMAL     58         true     2.70      0.07        9.43     6.39
assignment       5     CP_GLOBALS      choco/direct        OPTIMAL     58         true     2.70      0.10        10.08    3.07
assignment       5     CP_GLOBALS      z3/direct           OPTIMAL     58         true     2.70      0.04        51.11    50.65
assignment       5     CP_GLOBALS      scip/or-tools       OPTIMAL     58         true     2.70      0.74        17.21    16.66
assignment       5     CP_GLOBALS      highs/or-tools      OPTIMAL     58         true     2.70      0.65        18.04    22.12
assignment       5     CP_GLOBALS      auto:cp-sat/direct  OPTIMAL     58         true     2.70      0.00        18.61    18.61
job-shop         3     CP_GLOBALS      cp-sat/direct       OPTIMAL     11         true     4.25      0.08        7.12     6.94
job-shop         3     CP_GLOBALS      choco/direct        OPTIMAL     11         true     4.25      0.08        9.10     4.09
job-shop         3     CP_GLOBALS      z3/direct           OPTIMAL     11         true     4.25      0.05        13.89    14.01
job-shop         3     CP_GLOBALS      scip/or-tools       OPTIMAL     11         true     4.25      0.24        7.01     6.35
job-shop         3     CP_GLOBALS      highs/or-tools      OPTIMAL     11         true     4.25      0.21        18.47    14.55
job-shop         3     CP_GLOBALS      auto:cp-sat/direct  OPTIMAL     11         true     4.25      0.00        19.86    19.86
bit-vectors      8     SMT_BITVECTOR   z3/direct           FEASIBLE               true     2.70      0.01        10.36    8.87
bit-vectors      8     SMT_BITVECTOR   auto:z3/direct      FEASIBLE               true     2.70      0.00        9.05     9.05
integer-program  4     LINEAR_INTEGER  scip/or-tools       OPTIMAL     57         true     3.84      0.04        5.33     4.08
integer-program  4     LINEAR_INTEGER  highs/or-tools      OPTIMAL     57         true     3.84      0.04        11.48    14.17
integer-program  4     LINEAR_INTEGER  cp-sat/direct       OPTIMAL     57         true     3.84      0.09        5.37     4.94
integer-program  4     LINEAR_INTEGER  choco/direct        OPTIMAL     57         true     3.84      0.04        2.07     1.56
integer-program  4     LINEAR_INTEGER  z3/direct           OPTIMAL     57         true     3.84      0.02        9.47     9.06
integer-program  4     LINEAR_INTEGER  auto:scip/or-tools  OPTIMAL     57         true     3.84      0.00        16.76    16.76
```

## Route selection evidence (2026-11-26, scales 3 and 6, 3 seeds, 10 s timeout)

`RouteBenchmarkSpec` on one Linux x64 host: JVM 21, Node and a release `linuxX64` binary, with HiGHS 1.15.1 for the
Native route. Cells are median milliseconds of a fresh solver, including setup. A `*` marks a median where some seeds
timed out. MiniZinc routes are in their own section below. Every proof matched the known answer. This run replaced
the 2026-11-22 one (scales 1-6) after the pure-Kotlin and `Rational` optimisations and the technique selection that
sends integer objectives over linear models to branch and bound; the other routes moved within noise. HiGHS Wasm and
Native take only the linear families.

Scale 3:

| family | JVM kotlin | JVM z3 | JVM scip | JVM highs | JVM cp-sat | JVM choco | Node kotlin | Node highs wasm | Node z3 wasm | Native kotlin | Native highs | Native z3 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| n-queens | 10 | 32 | 357 | 1083 | 40 | 31 | 22 | — | 443 | 10 | — | 36 |
| graph-coloring | 4 | 17 | 18 | 14 | 11 | 3 | 7 | — | 54 | 4 | — | 15 |
| pigeonhole | 0 | 1531 | 2114 | 5384 | 3 | 0 | 1 | — | 4019 | 0 | — | 1527 |
| knapsack | 1 | 21 | 6 | 9 | 5 | 7 | 3 | 7 | 80 | 2 | 8 | 24 |
| assignment | 18 | 80 | 235 | 83 | 11 | 4 | 33 | — | 596 | 23 | — | 88 |
| job-shop | 5 | 17 | 10 | 14 | 9 | 3 | 9 | — | 39 | 5 | — | 20 |
| bit-vectors | 0 | 5 | — | — | — | — | 1 | — | 10 | 0 | — | 16 |
| integer-program | 1 | 11 | 7 | 8 | 6 | 3 | 1 | 7 | 58 | 0 | 9 | 16 |
| single-machine | 94 | 118 | 430 | 725 | 15 | 394* | 153 | — | 216 | 109 | — | 120 |

Scale 6:

| family | JVM kotlin | JVM z3 | JVM scip | JVM highs | JVM cp-sat | JVM choco | Node kotlin | Node highs wasm | Node z3 wasm | Native kotlin | Native highs | Native z3 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| n-queens | 23 | 1064 | 6347 | 3865 | 149 | 40 | 98 | — | 4798 | 46 | — | 1068 |
| graph-coloring | 6 | 16 | 26 | 13 | 15 | 3 | 18 | — | 61 | 8 | — | 15 |
| pigeonhole | 0 | timeout | timeout | timeout | 3 | 0 | 1 | — | timeout | 0 | — | timeout |
| knapsack | 1 | 39 | 6 | 8 | 5 | 11 | 9 | 11 | 94 | 2 | 8 | 40 |
| assignment | 117 | 231 | 1733 | 2345 | 17 | 7 | 211 | — | 1761 | 155 | — | 227 |
| job-shop | 4 | 14 | 10 | 15 | 8 | 2 | 16 | — | 39 | 6 | — | 14 |
| bit-vectors | 1 | 5 | — | — | — | — | 2 | — | 11 | 0 | — | 17 |
| integer-program | 7 | 16 | 7 | 8 | 8 | 10 | 13 | 7 | 81 | 4 | 8 | 23 |
| single-machine | 10000* | timeout | timeout | 9930* | 43 | timeout | timeout | — | timeout | 10000* | — | timeout |

Selection rules suggested by this historical run; the then-current registration orders followed rules 1, 2, 4, 5, 6, 9, 10, 11, 12 and 13:

1. **JVM, `CP_GLOBALS`: CP-SAT first, as the default policy already ranks it.** It is never the fastest on easy
   instances (its fixed cost is about 5-10 ms), but it is the only route that stays flat on single-machine scheduling,
   an optimisation over reified disjunctions. Choco and Kotlin are faster on satisfaction and assignment, but Choco
   times out on scheduling from scale 3. With the default race parallelism of 2, CP-SAT and Choco together cover
   every family here.
2. **JVM, `CP_GLOBALS`: rank MIP and Z3 last.** Counting arguments (pigeonhole) and large `allDifferent` instances
   (n-queens, assignment) make SCIP, HiGHS and Z3 seconds slower or time out.
3. **JVM, linear integer and 0-1 programs: no change needed.** Since the pure-Kotlin route solves them by branch and
   cut, it answers the knapsack and integer-program rows in 1-7 ms, ahead of every other route. On the wide-domain
   `bounded-knapsack` below it is the fastest route too, while Choco times out.
4. **Node and Native: Kotlin first for every model it supports, then HiGHS, then Z3.** `kotlin/direct` beats Z3 Wasm
   on every Node row by 3-100x, mostly through Wasm's fixed cost of about 40 ms and its search on `allDifferent`. On
   Native it beats or ties the Z3 C API everywhere; scheduling is within noise. HiGHS only takes linear models, and
   beats Z3 on every one of them (rule 12). Z3 remains the route for the rest of what Kotlin rejects.
5. **Kotlin on the JVM:** rank it after CP-SAT and Choco but before Z3 and MIP on
   `CP_GLOBALS`. It is faster than Z3 on every JVM row.

Gaps: the catalogue has no `NONLINEAR_INTEGER` or `PURE_BOOLEAN` family, and its bit-vector instance is trivial.
Rules for those classes remain the untested defaults. The linear and quadratic sections below cover real-valued models.

### MiniZinc routes (pinned 2.10.1 bundle, same run settings)

Set `MINIZINC_EXECUTABLE` to register them: the JVM gets the five engines, and Node gets Gecode through the CLI. The
number in brackets is the route's rank under the default policy (0 is tried first).

| family, scale | JVM cp-sat direct | JVM gecode | JVM chuffed | JVM cp-sat | JVM highs | JVM cbc | JVM highs or-tools | Node gecode CLI | Node kotlin |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| n-queens, 3 | 38 (0) | 263 (2) | 257 (3) | 410 (4) | 426 (8) | timeout (9) | 1091 (7) | 134 (0) | 22 |
| n-queens, 6 | 178 (0) | 581 (2) | timeout (3) | timeout (4) | 1036 (8) | timeout (9) | 3867 (7) | 149 (0) | 96 |
| pigeonhole, 6 | 5 (0) | 263 (2) | 244 (3) | 244 (4) | 287 (8) | 275 (9) | timeout (7) | 131 (0) | 1 |
| knapsack, 6 | 5 (4) | 267 (6) | 246 (7) | 257 (8) | 275 (2) | 269 (3) | 7 (1) | 132 (0) | 15 |
| assignment, 6 | 17 (0) | 262 (2) | 255 (3) | 295 (4) | 288 (8) | 283 (9) | 2347 (7) | 136 (0) | 202 |
| integer-program, 6 | 7 (4) | 264 (6) | 243 (7) | 254 (8) | 276 (2) | 274 (3) | 7 (1) | 134 (0) | 53 |
| single-machine, 3 | 16 (0) | 282 (2) | 251 (3) | 298 (4) | 668 (8) | 1288 (9) | 711 (7) | 148 (0) | 131 |
| single-machine, 6 | 33 (0) | 9776* (2) | 2799* (3) | 3890 (4) | timeout (8) | timeout (9) | 10000* (7) | 9639* (0) | timeout |

What they add to the rules:

6. **MiniZinc routes cost a fixed 240-290 ms on the JVM and about 130 ms through Node's CLI.** That is process start
   plus flattening, before any search. On small and medium models, they belong after every in-process route. The
   default policy breaks this on `LINEAR_INTEGER`: MIP affinity (+1.0) outweighs the compiled-route penalty (-0.5),
   so `highs/minizinc` and `cbc/minizinc` rank second and third, ahead of `cp-sat/direct` and `choco/direct`. Those
   two answer in 5 ms against about 270 ms.
7. **Flattening can dominate.** Chuffed and CP-SAT through MiniZinc time out on 28-queens, while CP-SAT direct
   solves it in 178 ms.
8. **MiniZinc's MIP decomposition of globals beats ours.** HiGHS through MiniZinc solves pigeonhole and assignment
   in under 300 ms, while `highs/or-tools`, fed this project's big-M rows, times out or takes seconds. This points at
   `solve-mip`'s lowering of `allDifferent`, not at HiGHS.
9. **On Node, order Kotlin, then Gecode through the CLI, then Z3 Wasm, when MiniZinc is installed.** Gecode's 130 ms
   floor loses to Z3 Wasm on tiny models. It wins on 28-queens, pigeonhole and assignment, where Z3 Wasm takes
   seconds. It finishes two of three scale-6 scheduling seeds, which neither Kotlin nor Z3 Wasm does.

### Native MiniZinc routes (2026-11-25, pinned 2.10.1 bundle, scales 3 and 6, 3 seeds, 10 s timeout)

`RouteBenchmarkSpec` from a release `linuxX64` binary, with `MINIZINC_EXECUTABLE` set, on the host of the 2026-11-21
baseline. Cells are median milliseconds; the number in brackets is the route's position in the order
`AutoBackend.load()` tries them. A `*` marks a median where some seeds timed out. Every proof matched the known answer.

| family, scale | kotlin | z3 native | gecode | chuffed | cp-sat | highs | cbc |
|---|---:|---:|---:|---:|---:|---:|---:|
| n-queens, 3 | 17 (0) | 40 (1) | 307 (2) | 288 (3) | 530 (4) | 475 (5) | timeout (6) |
| n-queens, 6 | 48 (0) | 7456 (1) | 298 (2) | timeout (3) | timeout (4) | 1052 (5) | timeout (6) |
| pigeonhole, 6 | 0 (0) | timeout (1) | 271 (2) | 251 (3) | 249 (4) | 286 (5) | 281 (6) |
| knapsack, 6 | 7 (0) | 25 (1) | 269 (2) | 249 (3) | 261 (4) | 277 (5) | 273 (6) |
| assignment, 6 | 156 (0) | 407 (1) | 268 (2) | 258 (3) | 297 (4) | 289 (5) | 284 (6) |
| job-shop, 6 | 5 (0) | 15 (1) | 264 (2) | 235 (3) | 252 (4) | 279 (5) | 277 (6) |
| integer-program, 6 | 28 (0) | 18 (1) | 267 (2) | 249 (3) | 255 (4) | 276 (5) | 269 (6) |
| single-machine, 3 | 102 (0) | 110 (1) | 279 (2) | 254 (3) | 297 (4) | 669 (5) | 1297 (6) |
| single-machine, 6 | 10000* (0) | timeout (1) | 9794* (2) | 2783* (3) | 3919 (4) | timeout (5) | timeout (6) |

10. **Native MiniZinc routes cost a fixed 235-300 ms, as on the JVM.** They belong after Kotlin and Z3 Native, which
    answer most rows in under 50 ms. Z3 Native loses to Gecode only on large `allDifferent` and counting models
    (28-queens, scale-6 pigeonhole), which Kotlin answers first anyway. Only CP-SAT through MiniZinc finishes every
    scale-6 scheduling seed.

## Linear and mixed-integer programs (2026-11-26, scales 4-16, 3 seeds, 30 s timeout)

`KT_CONSTRAINTS_ROUTE_BENCHMARK_FAMILIES=linear` runs `LinearCatalogue`, on the same host and binaries as above:

- `lp-planted`: dense LPs with `8·scale` columns and `5·scale` rows, built around a planted optimal primal-dual pair;
- `milp-knapsack`: 0/1 knapsacks with rational profits, solved by dynamic programming;
- `facility-location`: uncapacitated facility location with continuous shares, solved by enumerating open sets;
- `bounded-knapsack`: a knapsack with an integer objective and items taken 0..50 times, solved by dynamic programming.
  It has no reals, so CP-SAT and Choco take part too.

Every route gets `numericTolerance = NumericTolerance()`, so floating-point routes take part. Exact routes must
match the optimum exactly; floating-point ones within a relative 1e-4. Every answer did, and no route overran its
timeout by more than 2 s. The size column of a `ROUTE,` row is the column count for `lp-planted` and the knapsacks, and
facilities × customers for facility location. A `—` means the route did not take the model. The Kotlin columns were measured again on 2026-11-26 after Gomory cuts were
turned off by default (other routes unchanged). The Kotlin route also solves the two later binary families, `set-cover` and
`multi-knapsack`, within 2-89 ms at scale 16 on every platform; the other routes have not been measured on them yet. This run first exposed a
false optimality claim: HiGHS through OR-Tools, left at HiGHS' default 1e-4 relative gap because OR-Tools' wrapper
ignores its generic gap parameter, reported 29572 as optimal on a scale-16 bounded knapsack whose optimum is 29574. The
route now passes HiGHS' own gap options; its scale-16 bounded-knapsack cell was measured after that fix.

Scale 8:

| family | JVM kotlin | JVM z3 | JVM scip | JVM highs | JVM cp-sat | JVM choco | Node kotlin | Node highs wasm | Node z3 wasm | Native kotlin | Native highs | Native z3 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| lp-planted | 59 | 30000* | 22 | 16 | — | — | 78 | 48 | timeout | 76 | 32 | 30000* |
| milp-knapsack | 10 | timeout | 7 | 24 | — | — | 25 | 9 | timeout | 14 | 18 | timeout |
| facility-location | 46 | 1558 | 17 | 42 | — | — | 53 | 45 | 2101 | 39 | 31 | 1561 |
| bounded-knapsack | 9 | 203 | 8 | 19 | 13 | timeout | 22 | 7 | 174 | 10 | 19 | 203 |

Scale 16:

| family | JVM kotlin | JVM z3 | JVM scip | JVM highs | JVM cp-sat | JVM choco | Node kotlin | Node highs wasm | Node z3 wasm | Native kotlin | Native highs | Native z3 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| lp-planted | 397 | timeout | 69 | 53 | — | — | 552 | 194 | timeout | 700 | 147 | timeout |
| milp-knapsack | 15 | timeout | 7 | 18 | — | — | 53 | 12 | timeout | 34 | 16 | timeout |
| facility-location | 223 | timeout | 33 | 58 | — | — | 340 | 68 | timeout | 283 | 49 | timeout |
| bounded-knapsack | 6 | 608 | 9 | 13 | 30 | timeout | 24 | 11 | 214 | 14 | 21 | 614 |

11. **Exact LP and MILP: Kotlin, never Z3.** `kotlin/direct` is the fastest exact route on every row and platform,
    by 10-1000x. Z3 times out from scale 8 on the dense LPs and rational knapsacks; its optimizer also needs every claim
    confirmed (see [Z3](../explanation/backends/z3.md)). Kotlin already comes before Z3 everywhere.
12. **With a tolerance, floating-point routes are 2-6x faster than Kotlin on dense LPs and facility location at scale
    16.** Kotlin stays within 1 s on every row and within about 2-4x of them on the knapsacks, where its search closes
    the gap in a few nodes. It also returns exact answers. The fixed order keeps Kotlin first; on Node and Native, HiGHS now
    comes before Z3, because it wins every linear row both accept.
13. **JVM: keep SCIP and HiGHS after Z3.** They beat Z3 on linear rows, but are 2-20x slower on the `allDifferent`
    and counting models they also accept (n-queens, pigeonhole, assignment). A fixed order cannot tell those classes
    apart.

## Quadratic programs

This exploratory run is superseded by [the repeated measurements below](#repeated-route-selection-2026-12-03), including ojAlgo and coupled integer lots.

Measured on **2026-12-02**, with scales **2, 4 and 8**, **3 seeds** (0–2) and a **10 s timeout** per solve.
`KT_CONSTRAINTS_ROUTE_BENCHMARK_FAMILIES=quadratic` selects `QuadraticCatalogue`:

- `qp-planted`: `8·scale` real columns, positive-definite diagonal-plus-rank-one risk, and bounds with planted
  positive KKT multipliers on half the lower bounds;
- `least-squares`: `8·scale` bounded real columns, a full-rank triangular design block plus a dense row, and a
  planted interior zero-residual solution;
- `portfolio`: `8·scale` nonnegative weights summing to one, diagonal-plus-rank-one Markowitz risk and returns
  planted to satisfy the budget KKT conditions;
- `miqp-small`: `scale + 1` integer columns in 0..2 and one continuous column; separable convex squares whose exact
  optimum follows from rounding the integer centres and minimizing the continuous square.

All coefficients and known optima are rational and computed without a solver. `QuadraticCatalogueSpec` checks the
continuous families' convexity, primal feasibility, dual signs, stationarity and complementary slackness exactly,
enumerates a three-integer MIQP, and checks all scale-1 instances against `kotlin/direct` for all three seeds.

Host: Linux x64, Intel Xeon Gold 6226R at 2.90 GHz, 16 available logical CPUs; OpenJDK 21.0.13.1,
Gradle-managed Node 22.23.5, the `highs` npm package 1.16.0 and an optimized `linuxX64` release test binary. Z3 4.14.0 was
provisioned with `:solve-z3:extractZ3Native` and `KT_CONSTRAINTS_Z3_LIBRARY` pointed to the extracted library.
No native HiGHS library was available: that route is **not measured**, rather than a timeout or an unsupported QP.
MiniZinc was not enabled.

Use these settings with the JVM, Node and release Native commands under [Run measurements](#run-measurements):

```sh
export KT_CONSTRAINTS_ROUTE_BENCHMARK=1
export KT_CONSTRAINTS_ROUTE_BENCHMARK_FAMILIES=quadratic
export KT_CONSTRAINTS_ROUTE_BENCHMARK_SCALES="2 4 8"
export KT_CONSTRAINTS_ROUTE_BENCHMARK_SEEDS=3
export KT_CONSTRAINTS_ROUTE_BENCHMARK_TIMEOUT=10000
```

The harness gives every route `numericTolerance = NumericTolerance()`, allowing floating-point HiGHS to take part.
Exact objectives must match exactly; floating objectives must be within relative `1e-4` of the nonzero known optimum.
All 135 measured solves reached `OPTIMAL` and matched these checks; none failed, timed out or overran its limit.
Each family/route also had one untimed scale-1 warm-up. Platforms ran sequentially after compilation finished.

Cells below are median whole milliseconds over three seeds, including fresh solver creation, setup, lowering,
solving and result projection; model construction and registry eligibility checks are outside the timed interval.
A zero is below the timer's millisecond resolution. `—` means unsupported; `NM` means the runtime was unavailable.
CP-SAT, Choco, SCIP/HiGHS through OR-Tools, and Z3 do not declare the required quadratic optimization capability,
so they have no measured quadratic cells. HiGHS Wasm accepts continuous convex QPs but rejects MIQPs.

Scale 2 (QP columns: 16; MIQP columns: 4):

| family | JVM kotlin | Node kotlin | Node highs wasm | Native kotlin | Native highs |
|---|---:|---:|---:|---:|---:|
| qp-planted | 9 | 17 | 7 | 7 | NM |
| least-squares | 7 | 14 | 8 | 7 | NM |
| portfolio | 7 | 13 | 9 | 6 | NM |
| miqp-small | 2 | 3 | — | 0 | — |

Scale 4 (QP columns: 32; MIQP columns: 6):

| family | JVM kotlin | Node kotlin | Node highs wasm | Native kotlin | Native highs |
|---|---:|---:|---:|---:|---:|
| qp-planted | 29 | 49 | 21 | 35 | NM |
| least-squares | 36 | 92 | 38 | 55 | NM |
| portfolio | 15 | 38 | 21 | 25 | NM |
| miqp-small | 3 | 3 | — | 1 | — |

Scale 8 (QP columns: 64; MIQP columns: 10):

| family | JVM kotlin | Node kotlin | Node highs wasm | Native kotlin | Native highs |
|---|---:|---:|---:|---:|---:|
| qp-planted | 201 | 397 | 95 | 243 | NM |
| least-squares | 280 | 744 | 310 | 478 | NM |
| portfolio | 93 | 188 | 96 | 138 | NM |
| miqp-small | 5 | 10 | — | 4 | — |

**Superseded decision from this exploratory run: keep every `DefaultBackends` order unchanged.** Kotlin is the only eligible bundled JVM route
and the only measured Native route. On Node, HiGHS Wasm is faster on these continuous QPs, including 95 vs 397 ms
for planted QP at scale 8, but it does not solve MIQP. Promoting it in the fixed registration order would also
change earlier families: the recorded scale-3 Node integer program takes 1 ms in Kotlin against 7 ms in HiGHS,
and knapsack takes 3 vs 7 ms. The new data therefore does not establish a promotion without hurting recorded
families. Kotlin remains the first eligible exact QP/MIQP route on every platform; floating-point real routes
remain ineligible without explicit numeric tolerance consent. Native HiGHS needs measurements before any claim
about its relative performance. These small, structured convex families do not characterize arbitrary dense QPs
or difficult coupled MIQPs; seed-dependent timing spread is especially visible in least squares.

These are observations from the stated hosts and versions, not performance guarantees. See [Solvers and routes](solvers-and-routes.md) for the actual registered defaults and [Run tests and benchmarks](../how-to/contributing/run-tests-and-benchmarks.md) for reproduction steps.

## Repeated route selection (2026-12-03)

These measurements replace the preceding fixed-order and exploratory quadratic decisions for the measured classes.
Host: Linux x64, Intel Xeon Gold 6226R at 2.90 GHz, 16 logical CPUs online, OpenJDK 21.0.13.1,
Gradle-managed Node 22.23.5, Gradle 9.9.1 and Kotlin 2.4.21;
ojAlgo 57.7.0, Z3 4.14.0 on JVM and Native, Z3 Wasm 5.3.3, HiGHS npm 1.16.0, OR-Tools' HiGHS 1.12.0 for
`highs/or-tools`, and the HiGHS 1.16.0 C library provisioned by `:solve-highs:provisionHighsNative` for `highs/direct`
(through JNA 5.19.1) and `highs/native`.
The JVM used the Gradle test task, Node the Kotlin/JS Node task, and Native an optimized `linuxX64` release test
executable. Platforms and catalogue groups ran sequentially, with no other task from this work running in parallel.

Settings: **5 seeds (0–4), 3 fresh-solver repetitions per seed, 30,000 ms per solve**. Catalogue scales were **3 and 6**,
linear scales **4 and 8**, on every platform. Quadratic scales were **12 and 16 on JVM**, **8 and 12 on Node and Native**;
the latter keep exact MIQP search within the run budget after the JVM scale-16 lot instance took seconds to tens of seconds. Static catalogue families retain one
instance per scale, repeated three times; their seed does not change the model. The route/family warm-up uses scale 1. The JS harness skips opt-in measurements during Gradle test discovery,
so only the recorded execution measures them.
Native Z3 was extracted from the pinned Maven runtime using `:solve-z3:extractZ3Native`, with
`KT_CONSTRAINTS_Z3_LIBRARY=solve-z3/build/z3-native/linuxX64/libz3.so`; Native and JVM HiGHS used
`KT_CONSTRAINTS_HIGHS_LIBRARY` set by the provisioning task. **MiniZinc was not provisioned**, so its routes have no
cells or ranking evidence and rank after the measured routes of each class. Unavailable runtimes are not recorded as
timeouts.

Every `highs/wasm` solve now owns a Node worker so that cancellation and close can stop it; worker startup and module
initialization add about 70 ms per solve compared with the in-thread runs of 2026-12-02. This moves Kotlin ahead of HiGHS
Wasm for Node LP and MILP at these scales, while HiGHS Wasm remains first for Node continuous QPs.

**Z3 Wasm ran out of memory** in the 2026-12-02 run on Node at `set-cover` scale 8 (`Cannot enlarge memory arrays to size 2149113856
bytes`, the 2 GiB Wasm limit), and the Node process then hung instead of failing the solve. The linear group was
rerun without Z3 Wasm, and the 2026-12-03 run also excluded it from the Node linear group; its 2026-12-02 rows are kept, and the two linear cells it never reached (`set-cover` and
`multi-knapsack` at scale 8) are recorded as 0/5 at the timeout. Z3 Wasm already timed out on `lp-planted` and
`milp-knapsack` at scale 8, so this does not change any order. An exploratory catalogue run at scales 2 and 3 was
discarded: its 0–10 ms cells could not separate CP routes, whereas scale 6 exposes Choco's scheduling timeouts.

QP instances reach 64 and 96 real variables on Node/Native and 96 and 128 on JVM. `integer-lots` adds `8 + 2·scale` integers in 0..3, a budget equality
and one continuous variable: minimize seeded positive weighted squared distances to quarter-integer centres plus
`(cash - 1/3)^2` and an offset. Multiplying the integer cost by 16 gives integral costs; a budget-indexed dynamic
program computes the optimum exactly without any solver, in quadratic time. Small cases are checked independently
by exhaustive enumeration in `QuadraticCatalogueSpec`, including the continuous minimizer. Existing KKT and rounding
certificates still check the other families. The job-shop fixture is fixed and the bit-vector fixture remains small;
these measurements do not establish broad scheduling or bit-vector performance guarantees.

Use the commands under [Run measurements](#run-measurements), with the following environment for each group:

```sh
export KT_CONSTRAINTS_ROUTE_BENCHMARK=1
export KT_CONSTRAINTS_ROUTE_BENCHMARK_SEEDS=5
export KT_CONSTRAINTS_ROUTE_BENCHMARK_REPEATS=3
export KT_CONSTRAINTS_ROUTE_BENCHMARK_TIMEOUT=30000
# Run each pair separately on JVM, Node, then the release Native executable:
export KT_CONSTRAINTS_ROUTE_BENCHMARK_FAMILIES=catalogue
export KT_CONSTRAINTS_ROUTE_BENCHMARK_SCALES="3 6"
# linear: "4 8"; quadratic: JVM "12 16", Node/Native "8 12"
```

This sandbox also required `-Pkotlin.compiler.execution.strategy=in-process` on Gradle invocations, because the
Kotlin daemon could not write its marker directory. Node measurement commands also use
`-PmochaTimeout=21600s`, matching the benchmark test's six-hour limit instead of the ordinary 180-second Mocha limit. The raw rows are committed as
`documentation/benchmarks/routes-2026-12-03-{jvm,node,native}.csv`. `BenchmarkOrderDerivationSpec` (in
`:solve-auto` JVM tests) applies the rule below to those files and fails if `BenchmarkOrder` differs, printing the
derived table: after a new run, replace the files and install the printed orders.

Each cell is **median milliseconds (solved seeds / seeds)**. A seed time is the median of its three fresh-solver
runs, and a seed counts as solved only if all three establish the expected status. Any unsuccessful seed contributes
30,000 ms to the row median. Timings include solver creation, setup, translation, solve, projection and close, while model
construction, backend loading and registry eligibility checks are outside the timed interval. Exact optima must match
exactly; floating-point real routes receive explicit `NumericTolerance()` and must agree within relative `1e-4`.
A dash means no eligible measured route, not a measured failure.

Recorded outcomes count a seed only when every repetition succeeds:

| Platform | Rows | Solved seeds | Route exceptions | Overruns above 32 s |
|---|---:|---:|---:|---:|
| jvm | 218 | 841/882 | 0 | 0 |
| node | 92 | 352/380 | 0 | 0 |
| native | 92 | 365/380 | 0 | 0 |

Every reported proof passed the independent known-answer check. An unsolved seed is not an infeasibility or optimality claim.

### JVM

| family | scale | cp-sat/direct | choco/direct | kotlin/direct | ojalgo/direct | z3/direct | scip/or-tools | highs/or-tools | highs/direct |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| bounded-knapsack | 4 | 7 (5/5) | 30000 (0/5) | 1 (5/5) | 4 (5/5) | 47 (5/5) | 7 (5/5) | 10 (5/5) | 13 (5/5) |
| bounded-knapsack | 8 | 13 (5/5) | 30000 (0/5) | 6 (5/5) | 5 (5/5) | 198 (5/5) | 8 (5/5) | 20 (5/5) | 14 (5/5) |
| facility-location | 4 | — | — | 3 (5/5) | 8 (5/5) | 83 (5/5) | 8 (5/5) | 13 (5/5) | 16 (5/5) |
| facility-location | 8 | — | — | 16 (5/5) | 17 (5/5) | 1335 (5/5) | 16 (5/5) | 24 (5/5) | 25 (5/5) |
| lp-planted | 4 | — | — | 9 (5/5) | 3 (5/5) | 793 (5/5) | 9 (5/5) | 4 (5/5) | 7 (5/5) |
| lp-planted | 8 | — | — | 62 (5/5) | 6 (5/5) | 25087 (3/5) | 18 (5/5) | 11 (5/5) | 11 (5/5) |
| milp-knapsack | 4 | — | — | 3 (5/5) | 9 (5/5) | 157 (5/5) | 6 (5/5) | 9 (5/5) | 13 (5/5) |
| milp-knapsack | 8 | — | — | 20 (5/5) | 10 (5/5) | 30000 (0/5) | 7 (5/5) | 14 (5/5) | 13 (5/5) |
| multi-knapsack | 4 | 8 (5/5) | 4 (5/5) | 1 (5/5) | 3 (5/5) | 34 (5/5) | 7 (5/5) | 10 (5/5) | 13 (5/5) |
| multi-knapsack | 8 | 9 (5/5) | 84 (5/5) | 9 (5/5) | 5 (5/5) | 92 (5/5) | 11 (5/5) | 19 (5/5) | 15 (5/5) |
| set-cover | 4 | 6 (5/5) | 3 (5/5) | 0 (5/5) | 3 (5/5) | 12 (5/5) | 7 (5/5) | 10 (5/5) | 17 (5/5) |
| set-cover | 8 | 8 (5/5) | 1 (5/5) | 1 (5/5) | 3 (5/5) | 18 (5/5) | 8 (5/5) | 12 (5/5) | 18 (5/5) |
| integer-lots | 12 | — | — | 1359 (5/5) | 5539 (5/5) | — | — | — | — |
| integer-lots | 16 | — | — | 9371 (5/5) | 30000 (2/5) | — | — | — | — |
| least-squares | 12 | — | — | 1515 (5/5) | 472 (5/5) | — | — | — | 481 (5/5) |
| least-squares | 16 | — | — | 5446 (5/5) | 1658 (5/5) | — | — | — | 1673 (5/5) |
| miqp-small | 12 | — | — | 14 (5/5) | 10 (5/5) | — | — | — | — |
| miqp-small | 16 | — | — | 20 (5/5) | 10 (5/5) | — | — | — | — |
| portfolio | 12 | — | — | 195 (5/5) | 79 (5/5) | — | — | — | 88 (5/5) |
| portfolio | 16 | — | — | 547 (5/5) | 217 (5/5) | — | — | — | 229 (5/5) |
| qp-planted | 12 | — | — | 503 (5/5) | 101 (5/5) | — | — | — | 94 (5/5) |
| qp-planted | 16 | — | — | 1147 (5/5) | 193 (5/5) | — | — | — | 199 (5/5) |
| assignment | 3 | 12 (5/5) | 2 (5/5) | 16 (5/5) | — | 83 (5/5) | 247 (5/5) | 140 (5/5) | — |
| assignment | 6 | 16 (5/5) | 4 (5/5) | 111 (5/5) | — | 243 (5/5) | 1738 (5/5) | 2339 (5/5) | — |
| bit-vectors | 3 | — | — | 0 (1/1) | — | 8 (1/1) | — | — | — |
| bit-vectors | 6 | — | — | 0 (1/1) | — | 8 (1/1) | — | — | — |
| graph-coloring | 3 | 9 (1/1) | 2 (1/1) | 2 (1/1) | — | 13 (1/1) | 16 (1/1) | 14 (1/1) | — |
| graph-coloring | 6 | 15 (1/1) | 1 (1/1) | 5 (1/1) | — | 15 (1/1) | 25 (1/1) | 15 (1/1) | — |
| integer-program | 3 | 6 (5/5) | 3 (5/5) | 0 (5/5) | 2 (5/5) | 14 (5/5) | 6 (5/5) | 9 (5/5) | 14 (5/5) |
| integer-program | 6 | 6 (5/5) | 10 (5/5) | 1 (5/5) | 1 (5/5) | 15 (5/5) | 6 (5/5) | 9 (5/5) | 13 (5/5) |
| job-shop | 3 | 8 (1/1) | 2 (1/1) | 4 (1/1) | — | 14 (1/1) | 9 (1/1) | 18 (1/1) | — |
| job-shop | 6 | 7 (1/1) | 1 (1/1) | 3 (1/1) | — | 13 (1/1) | 9 (1/1) | 17 (1/1) | — |
| knapsack | 3 | 5 (5/5) | 3 (5/5) | 2 (5/5) | 5 (5/5) | 22 (5/5) | 6 (5/5) | 9 (5/5) | 13 (5/5) |
| knapsack | 6 | 5 (5/5) | 8 (5/5) | 3 (5/5) | 5 (5/5) | 37 (5/5) | 6 (5/5) | 10 (5/5) | 12 (5/5) |
| n-queens | 3 | 38 (1/1) | 12 (1/1) | 5 (1/1) | — | 33 (1/1) | 369 (1/1) | 1097 (1/1) | — |
| n-queens | 6 | 146 (1/1) | 36 (1/1) | 26 (1/1) | — | 1054 (1/1) | 6339 (1/1) | 3895 (1/1) | — |
| pigeonhole | 3 | 2 (1/1) | 0 (1/1) | 0 (1/1) | — | 1534 (1/1) | 2122 (1/1) | 5308 (1/1) | — |
| pigeonhole | 6 | 2 (1/1) | 0 (1/1) | 0 (1/1) | — | 30000 (0/1) | 30000 (0/1) | 30000 (0/1) | — |
| single-machine | 3 | 15 (5/5) | 802 (5/5) | 147 (5/5) | — | 167 (5/5) | 431 (5/5) | 727 (5/5) | — |
| single-machine | 6 | 32 (5/5) | 30000 (0/5) | 18263 (3/5) | — | 30000 (1/5) | 30000 (0/5) | 9952 (3/5) | — |

### Node

| family | scale | kotlin/direct | highs/wasm | z3/wasm |
|---|---:|---:|---:|---:|
| bounded-knapsack | 4 | 4 (5/5) | 80 (5/5) | 141 (5/5) |
| bounded-knapsack | 8 | 23 (5/5) | 83 (5/5) | 164 (5/5) |
| facility-location | 4 | 8 (5/5) | 84 (5/5) | 306 (5/5) |
| facility-location | 8 | 41 (5/5) | 97 (5/5) | 2101 (5/5) |
| lp-planted | 4 | 16 (5/5) | 82 (5/5) | 853 (5/5) |
| lp-planted | 8 | 95 (5/5) | 96 (5/5) | 30000 (0/5) |
| milp-knapsack | 4 | 12 (5/5) | 79 (5/5) | 216 (5/5) |
| milp-knapsack | 8 | 30 (5/5) | 81 (5/5) | 30000 (0/5) |
| multi-knapsack | 4 | 7 (5/5) | 79 (5/5) | 116 (5/5) |
| multi-knapsack | 8 | 31 (5/5) | 83 (5/5) | 30000 (0/5) |
| set-cover | 4 | 2 (5/5) | 82 (5/5) | 46 (5/5) |
| set-cover | 8 | 5 (5/5) | 83 (5/5) | 30000 (0/5) |
| integer-lots | 8 | 563 (5/5) | — | — |
| integer-lots | 12 | 5092 (5/5) | — | — |
| least-squares | 8 | 553 (5/5) | 224 (5/5) | — |
| least-squares | 12 | 4543 (5/5) | 1415 (5/5) | — |
| miqp-small | 8 | 14 (5/5) | — | — |
| miqp-small | 12 | 41 (5/5) | — | — |
| portfolio | 8 | 100 (5/5) | 116 (5/5) | — |
| portfolio | 12 | 291 (5/5) | 191 (5/5) | — |
| qp-planted | 8 | 261 (5/5) | 116 (5/5) | — |
| qp-planted | 12 | 923 (5/5) | 212 (5/5) | — |
| assignment | 3 | 29 (5/5) | — | 585 (5/5) |
| assignment | 6 | 207 (5/5) | — | 1533 (5/5) |
| bit-vectors | 3 | 1 (1/1) | — | 10 (1/1) |
| bit-vectors | 6 | 1 (1/1) | — | 10 (1/1) |
| graph-coloring | 3 | 6 (1/1) | — | 48 (1/1) |
| graph-coloring | 6 | 37 (1/1) | — | 61 (1/1) |
| integer-program | 3 | 1 (5/5) | 81 (5/5) | 53 (5/5) |
| integer-program | 6 | 4 (5/5) | 79 (5/5) | 66 (5/5) |
| job-shop | 3 | 8 (1/1) | — | 37 (1/1) |
| job-shop | 6 | 11 (1/1) | — | 38 (1/1) |
| knapsack | 3 | 5 (5/5) | 83 (5/5) | 79 (5/5) |
| knapsack | 6 | 11 (5/5) | 81 (5/5) | 93 (5/5) |
| n-queens | 3 | 20 (1/1) | — | 443 (1/1) |
| n-queens | 6 | 88 (1/1) | — | 4836 (1/1) |
| pigeonhole | 3 | 0 (1/1) | — | 4182 (1/1) |
| pigeonhole | 6 | 2 (1/1) | — | 30000 (0/1) |
| single-machine | 3 | 254 (5/5) | — | 498 (5/5) |
| single-machine | 6 | 30000 (2/5) | — | 30000 (1/5) |

### Native linuxX64 release

| family | scale | kotlin/direct | highs/native | z3/native |
|---|---:|---:|---:|---:|
| bounded-knapsack | 4 | 2 (5/5) | 13 (5/5) | 45 (5/5) |
| bounded-knapsack | 8 | 13 (5/5) | 14 (5/5) | 196 (5/5) |
| facility-location | 4 | 4 (5/5) | 17 (5/5) | 88 (5/5) |
| facility-location | 8 | 30 (5/5) | 25 (5/5) | 1331 (5/5) |
| lp-planted | 4 | 13 (5/5) | 9 (5/5) | 791 (5/5) |
| lp-planted | 8 | 108 (5/5) | 18 (5/5) | 25164 (3/5) |
| milp-knapsack | 4 | 5 (5/5) | 12 (5/5) | 164 (5/5) |
| milp-knapsack | 8 | 18 (5/5) | 13 (5/5) | 30000 (0/5) |
| multi-knapsack | 4 | 3 (5/5) | 13 (5/5) | 39 (5/5) |
| multi-knapsack | 8 | 17 (5/5) | 14 (5/5) | 92 (5/5) |
| set-cover | 4 | 1 (5/5) | 17 (5/5) | 20 (5/5) |
| set-cover | 8 | 3 (5/5) | 17 (5/5) | 20 (5/5) |
| integer-lots | 8 | 340 (5/5) | — | — |
| integer-lots | 12 | 3436 (5/5) | — | — |
| least-squares | 8 | 370 (5/5) | 105 (5/5) | — |
| least-squares | 12 | 3220 (5/5) | 985 (5/5) | — |
| miqp-small | 8 | 5 (5/5) | — | — |
| miqp-small | 12 | 18 (5/5) | — | — |
| portfolio | 8 | 76 (5/5) | 43 (5/5) | — |
| portfolio | 12 | 234 (5/5) | 104 (5/5) | — |
| qp-planted | 8 | 179 (5/5) | 40 (5/5) | — |
| qp-planted | 12 | 601 (5/5) | 106 (5/5) | — |
| assignment | 3 | 29 (5/5) | — | 78 (5/5) |
| assignment | 6 | 215 (5/5) | — | 242 (5/5) |
| bit-vectors | 3 | 0 (1/1) | — | 11 (1/1) |
| bit-vectors | 6 | 0 (1/1) | — | 11 (1/1) |
| graph-coloring | 3 | 5 (1/1) | — | 15 (1/1) |
| graph-coloring | 6 | 12 (1/1) | — | 18 (1/1) |
| integer-program | 3 | 0 (5/5) | 13 (5/5) | 15 (5/5) |
| integer-program | 6 | 1 (5/5) | 13 (5/5) | 17 (5/5) |
| job-shop | 3 | 5 (1/1) | — | 15 (1/1) |
| job-shop | 6 | 6 (1/1) | — | 15 (1/1) |
| knapsack | 3 | 2 (5/5) | 13 (5/5) | 24 (5/5) |
| knapsack | 6 | 5 (5/5) | 12 (5/5) | 40 (5/5) |
| n-queens | 3 | 12 (1/1) | — | 31 (1/1) |
| n-queens | 6 | 60 (1/1) | — | 1046 (1/1) |
| pigeonhole | 3 | 0 (1/1) | — | 1531 (1/1) |
| pigeonhole | 6 | 0 (1/1) | — | 30000 (0/1) |
| single-machine | 3 | 281 (5/5) | — | 163 (5/5) |
| single-machine | 6 | 30000 (2/5) | — | 30000 (1/5) |

### Derived per-class orders

For each class and route, take the median of its family/scale row medians, weighting each row equally. First group
routes that solved every measured eligible seed; routes with any failed seed follow them. Within each group, form
a tie band from the fastest remaining median through 110% of that value, preserve the preceding global registration
order within that band, then repeat. Unsupported families do not count as failures. This avoids conflating class
preference with the separate eligibility checks. The raw `rank` column records the eligible registration order at
measurement time, before these new class preferences.

The following static tables are recorded in `BenchmarkOrder`; `BenchmarkRanking` scores position `i` in a list of
length `n` as `-i/n`, and an unlisted route as `-1`. Unmeasured classes receive no opinion. Registration order breaks
score ties; unlisted routes remain usable during fallback. Node measurements do not change browser selection.

| Platform | ProblemClass | Fastest first |
|---|---|---|
| jvm | `BINARY_PROGRAM` | `kotlin/direct` → `choco/direct` → `ojalgo/direct` → `cp-sat/direct` → `scip/or-tools` → `highs/or-tools` → `highs/direct` → `z3/direct` |
| jvm | `CP_GLOBALS` | `cp-sat/direct` → `choco/direct` → `kotlin/direct` → `z3/direct` → `scip/or-tools` → `highs/or-tools` |
| jvm | `LINEAR_INTEGER` | `kotlin/direct` → `ojalgo/direct` → `cp-sat/direct` → `scip/or-tools` → `highs/or-tools` → `highs/direct` → `z3/direct` → `choco/direct` |
| jvm | `LINEAR_PROGRAM` | `ojalgo/direct` → `highs/or-tools` → `highs/direct` → `scip/or-tools` → `kotlin/direct` → `z3/direct` |
| jvm | `MIXED_INTEGER_PROGRAM` | `scip/or-tools` → `kotlin/direct` → `ojalgo/direct` → `highs/or-tools` → `highs/direct` → `z3/direct` |
| jvm | `MIXED_INTEGER_QUADRATIC_PROGRAM` | `kotlin/direct` → `ojalgo/direct` |
| jvm | `QUADRATIC_PROGRAM` | `ojalgo/direct` → `highs/direct` → `kotlin/direct` |
| jvm | `SMT_BITVECTOR` | `kotlin/direct` → `z3/direct` |
| node | `BINARY_PROGRAM` | `kotlin/direct` → `highs/wasm` → `z3/wasm` |
| node | `CP_GLOBALS` | `kotlin/direct` → `z3/wasm` |
| node | `LINEAR_INTEGER` | `kotlin/direct` → `highs/wasm` → `z3/wasm` |
| node | `LINEAR_PROGRAM` | `kotlin/direct` → `highs/wasm` → `z3/wasm` |
| node | `MIXED_INTEGER_PROGRAM` | `kotlin/direct` → `highs/wasm` → `z3/wasm` |
| node | `MIXED_INTEGER_QUADRATIC_PROGRAM` | `kotlin/direct` |
| node | `QUADRATIC_PROGRAM` | `highs/wasm` → `kotlin/direct` |
| node | `SMT_BITVECTOR` | `kotlin/direct` → `z3/wasm` |
| native | `BINARY_PROGRAM` | `kotlin/direct` → `highs/native` → `z3/native` |
| native | `CP_GLOBALS` | `kotlin/direct` → `z3/native` |
| native | `LINEAR_INTEGER` | `kotlin/direct` → `highs/native` → `z3/native` |
| native | `LINEAR_PROGRAM` | `highs/native` → `kotlin/direct` → `z3/native` |
| native | `MIXED_INTEGER_PROGRAM` | `kotlin/direct` → `highs/native` → `z3/native` |
| native | `MIXED_INTEGER_QUADRATIC_PROGRAM` | `kotlin/direct` |
| native | `QUADRATIC_PROGRAM` | `highs/native` → `kotlin/direct` |
| native | `SMT_BITVECTOR` | `kotlin/direct` → `z3/native` |

Class aggregates (median of row medians and total solved seeds) make the ordering reproducible:

| Platform | ProblemClass | Route | Median ms | Solved seeds |
|---|---|---|---:|---:|
| jvm | `BINARY_PROGRAM` | `kotlin/direct` | 1.5 | 30/30 |
| jvm | `BINARY_PROGRAM` | `choco/direct` | 3.5 | 30/30 |
| jvm | `BINARY_PROGRAM` | `ojalgo/direct` | 4 | 30/30 |
| jvm | `BINARY_PROGRAM` | `cp-sat/direct` | 7 | 30/30 |
| jvm | `BINARY_PROGRAM` | `scip/or-tools` | 7 | 30/30 |
| jvm | `BINARY_PROGRAM` | `highs/or-tools` | 10 | 30/30 |
| jvm | `BINARY_PROGRAM` | `highs/direct` | 14 | 30/30 |
| jvm | `BINARY_PROGRAM` | `z3/direct` | 28 | 30/30 |
| jvm | `CP_GLOBALS` | `cp-sat/direct` | 13.5 | 28/28 |
| jvm | `CP_GLOBALS` | `choco/direct` | 2 | 23/28 |
| jvm | `CP_GLOBALS` | `kotlin/direct` | 5 | 26/28 |
| jvm | `CP_GLOBALS` | `z3/direct` | 125 | 23/28 |
| jvm | `CP_GLOBALS` | `scip/or-tools` | 400 | 22/28 |
| jvm | `CP_GLOBALS` | `highs/or-tools` | 912 | 25/28 |
| jvm | `LINEAR_INTEGER` | `kotlin/direct` | 1 | 20/20 |
| jvm | `LINEAR_INTEGER` | `ojalgo/direct` | 3 | 20/20 |
| jvm | `LINEAR_INTEGER` | `cp-sat/direct` | 6.5 | 20/20 |
| jvm | `LINEAR_INTEGER` | `scip/or-tools` | 6.5 | 20/20 |
| jvm | `LINEAR_INTEGER` | `highs/or-tools` | 9.5 | 20/20 |
| jvm | `LINEAR_INTEGER` | `highs/direct` | 13.5 | 20/20 |
| jvm | `LINEAR_INTEGER` | `z3/direct` | 31 | 20/20 |
| jvm | `LINEAR_INTEGER` | `choco/direct` | 15005 | 10/20 |
| jvm | `LINEAR_PROGRAM` | `ojalgo/direct` | 4.5 | 10/10 |
| jvm | `LINEAR_PROGRAM` | `highs/or-tools` | 7.5 | 10/10 |
| jvm | `LINEAR_PROGRAM` | `highs/direct` | 9 | 10/10 |
| jvm | `LINEAR_PROGRAM` | `scip/or-tools` | 13.5 | 10/10 |
| jvm | `LINEAR_PROGRAM` | `kotlin/direct` | 35.5 | 10/10 |
| jvm | `LINEAR_PROGRAM` | `z3/direct` | 12940 | 8/10 |
| jvm | `MIXED_INTEGER_PROGRAM` | `scip/or-tools` | 7.5 | 20/20 |
| jvm | `MIXED_INTEGER_PROGRAM` | `kotlin/direct` | 9.5 | 20/20 |
| jvm | `MIXED_INTEGER_PROGRAM` | `ojalgo/direct` | 9.5 | 20/20 |
| jvm | `MIXED_INTEGER_PROGRAM` | `highs/or-tools` | 13.5 | 20/20 |
| jvm | `MIXED_INTEGER_PROGRAM` | `highs/direct` | 14.5 | 20/20 |
| jvm | `MIXED_INTEGER_PROGRAM` | `z3/direct` | 746 | 15/20 |
| jvm | `MIXED_INTEGER_QUADRATIC_PROGRAM` | `kotlin/direct` | 689.5 | 20/20 |
| jvm | `MIXED_INTEGER_QUADRATIC_PROGRAM` | `ojalgo/direct` | 2774.5 | 17/20 |
| jvm | `QUADRATIC_PROGRAM` | `ojalgo/direct` | 205 | 30/30 |
| jvm | `QUADRATIC_PROGRAM` | `highs/direct` | 214 | 30/30 |
| jvm | `QUADRATIC_PROGRAM` | `kotlin/direct` | 847 | 30/30 |
| jvm | `SMT_BITVECTOR` | `kotlin/direct` | 0 | 2/2 |
| jvm | `SMT_BITVECTOR` | `z3/direct` | 8 | 2/2 |
| node | `BINARY_PROGRAM` | `kotlin/direct` | 6 | 30/30 |
| node | `BINARY_PROGRAM` | `highs/wasm` | 82.5 | 30/30 |
| node | `BINARY_PROGRAM` | `z3/wasm` | 104.5 | 20/30 |
| node | `CP_GLOBALS` | `kotlin/direct` | 24.5 | 25/28 |
| node | `CP_GLOBALS` | `z3/wasm` | 541.5 | 23/28 |
| node | `LINEAR_INTEGER` | `kotlin/direct` | 4 | 20/20 |
| node | `LINEAR_INTEGER` | `highs/wasm` | 80.5 | 20/20 |
| node | `LINEAR_INTEGER` | `z3/wasm` | 103.5 | 20/20 |
| node | `LINEAR_PROGRAM` | `kotlin/direct` | 55.5 | 10/10 |
| node | `LINEAR_PROGRAM` | `highs/wasm` | 89 | 10/10 |
| node | `LINEAR_PROGRAM` | `z3/wasm` | 15426.5 | 5/10 |
| node | `MIXED_INTEGER_PROGRAM` | `kotlin/direct` | 21 | 20/20 |
| node | `MIXED_INTEGER_PROGRAM` | `highs/wasm` | 82.5 | 20/20 |
| node | `MIXED_INTEGER_PROGRAM` | `z3/wasm` | 1203.5 | 15/20 |
| node | `MIXED_INTEGER_QUADRATIC_PROGRAM` | `kotlin/direct` | 302 | 20/20 |
| node | `QUADRATIC_PROGRAM` | `highs/wasm` | 201.5 | 30/30 |
| node | `QUADRATIC_PROGRAM` | `kotlin/direct` | 422 | 30/30 |
| node | `SMT_BITVECTOR` | `kotlin/direct` | 1 | 2/2 |
| node | `SMT_BITVECTOR` | `z3/wasm` | 10 | 2/2 |
| native | `BINARY_PROGRAM` | `kotlin/direct` | 3 | 30/30 |
| native | `BINARY_PROGRAM` | `highs/native` | 13.5 | 30/30 |
| native | `BINARY_PROGRAM` | `z3/native` | 31.5 | 30/30 |
| native | `CP_GLOBALS` | `kotlin/direct` | 12 | 25/28 |
| native | `CP_GLOBALS` | `z3/native` | 120.5 | 23/28 |
| native | `LINEAR_INTEGER` | `kotlin/direct` | 1.5 | 20/20 |
| native | `LINEAR_INTEGER` | `highs/native` | 13 | 20/20 |
| native | `LINEAR_INTEGER` | `z3/native` | 31 | 20/20 |
| native | `LINEAR_PROGRAM` | `highs/native` | 13.5 | 10/10 |
| native | `LINEAR_PROGRAM` | `kotlin/direct` | 60.5 | 10/10 |
| native | `LINEAR_PROGRAM` | `z3/native` | 12977.5 | 8/10 |
| native | `MIXED_INTEGER_PROGRAM` | `kotlin/direct` | 11.5 | 20/20 |
| native | `MIXED_INTEGER_PROGRAM` | `highs/native` | 15 | 20/20 |
| native | `MIXED_INTEGER_PROGRAM` | `z3/native` | 747.5 | 15/20 |
| native | `MIXED_INTEGER_QUADRATIC_PROGRAM` | `kotlin/direct` | 179 | 20/20 |
| native | `QUADRATIC_PROGRAM` | `highs/native` | 104.5 | 30/30 |
| native | `QUADRATIC_PROGRAM` | `kotlin/direct` | 302 | 30/30 |
| native | `SMT_BITVECTOR` | `kotlin/direct` | 0 | 2/2 |
| native | `SMT_BITVECTOR` | `z3/native` | 11 | 2/2 |

The global JVM registration order moves ojAlgo before Z3 where their overlapping measured classes justify it;
CP-SAT, Choco and Kotlin retain their preceding order, and SCIP and HiGHS follow Z3. Node and Native retain their
global registration orders. These orders cover ties and unmeasured classes; the per-class table determines measured
preferences. The explicit `RankingPolicy.REGISTRATION_ORDER` policy remains available. Without numeric tolerance,
floating-point real routes are rejected before scoring, so exact LP, MILP, QP and MIQP models still reach Kotlin.
Native HiGHS 1.16 is now first for Native LP and continuous QP; JVM `highs/direct` ties ojAlgo on
continuous QP and trails OR-Tools' HiGHS by a few milliseconds per solve on linear classes. Unprovisioned routes need
measurements before receiving a new class preference. These are observations on this host
and catalogue, not a prediction for every instance or a substitute for support and proof checks.
