# Kt-Constraints

**One typed constraint model for Kotlin, Java, TypeScript and C, solved by Z3, CP-SAT, Choco, SCIP, HiGHS,
ojAlgo, MiniZinc or a pure-Kotlin engine on the JVM, Node, the browser and native targets, with exact model arithmetic.**

[![CI](https://github.com/kt-misc/kt-constraints/actions/workflows/ci.yml/badge.svg)](https://github.com/kt-misc/kt-constraints/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)
![Kotlin Multiplatform](https://img.shields.io/badge/Kotlin-Multiplatform-7F52FF.svg)
[![Release](https://img.shields.io/github/v/release/kt-misc/kt-constraints)](https://github.com/kt-misc/kt-constraints/releases)

Kt-Constraints is a Kotlin Multiplatform library for constraint programming, SMT, linear/mixed-integer programming
(LP/MILP) and convex quadratic programming (QP/MIQP). You describe a problem once, as an immutable,
solver-independent model. The library hands it to a solver
suited to the problem and platform, and reports which solver answered and what it actually proved.

**[Documentation](https://kt-misc.github.io/kt-constraints/)**: tutorials for each language, a cookbook of classic
problems, the full reference with the [API docs](https://kt-misc.github.io/kt-constraints/api/), and how it all works inside.

```kotlin
import io.github.gciatto.ktconstraints.model.ConstraintScope
import io.github.gciatto.ktconstraints.solve.kotlin.KotlinBackend
import io.github.gciatto.ktconstraints.solve.spi.withSolver

suspend fun main() =
    ConstraintScope.empty {
        val x = intVar("x", 0..10)
        val y = realVar("y")
        add(y ge 0)
        add((x + y) le 4.5)
        add((x + y * 3) le 6)
        maximize(x * 3 + y * 2)

        val result = KotlinBackend().withSolver { it.solve(buildModel()) }
        println("${result.status}: ${result.realObjectiveValue}") // OPTIMAL: 13
        println("x = ${result.assignment?.valueOf(x)}, y = ${result.assignment?.valueOf(y)}") // x = 4, y = 1/2
    }
```

This is the tested model from the [LP/MILP guide](https://kt-misc.github.io/kt-constraints/how-to/linear-programs/),
which also shows its continuous LP relaxation, Java and TypeScript usage, and floating-point solver options.

## Why Kt-Constraints

- **One model, many solvers.** Expressions, domains and global constraints are plain immutable values with no
  solver inside them. Global constraints such as `Circuit` and `Cumulative` stay global until a specific solver
  lowers them, so each solver can use its native propagator.
- **Exact by construction.** Integers are arbitrary-precision, reals are exact rationals (`0.1` really is `1/10`),
  and bit-vectors have a fixed width. Out-of-range values are never silently truncated and constraints are never
  dropped. Floating-point routes require explicit `NumericTolerance` consent for real models.
- **Honest answers.** A result says whether it is `OPTIMAL`, `FEASIBLE`, `INFEASIBLE`, `UNBOUNDED` or `UNKNOWN`, and which solver
  produced it. A timeout keeps the best solution found so far, but never calls it optimal. A solver that cannot
  represent your model rejects it up front and says why. Kotlin's exact simplex checks optimality, infeasibility and
  unboundedness certificates internally; these are not exported, and MILP proofs also depend on branch and bound.
- **Choose the technique automatically.** Model analysis guides route eligibility; inside the Kotlin engine,
  linear optimization uses exact simplex and branch and bound, while satisfaction and integer optimization with
  logic or globals use SAT. Route selection and technique selection are separate.
- **Runs where your code runs.** It works on the JVM, Node, browsers (through WebAssembly) and Kotlin/Native
  desktop targets, with idiomatic APIs for Kotlin, Java and TypeScript, plus a C shared library.
- **More than one-shot solving.** There are streams of solutions, incremental checks and optimization with
  checkpoints, assumptions and unsat cores on Kotlin and Z3, and constraint stores for logic-programming engines.

## What you can model today

| | |
|---|---|
| **Sorts** | Booleans, bounded and unbounded integers, exact reals, fixed-width bit-vectors |
| **Expressions** | Boolean connectives, integer and real arithmetic, comparisons, `min`/`max`/`abs`, int↔real and bool↔int conversions, bit-vector arithmetic and comparisons |
| **Global constraints** | `allDifferent`, `element`, `table`, `regular` (automata), `circuit`, `subCircuit`, `inverse`, `cumulative`, `disjunctive`, `binPacking`, `noOverlap2D`, `count`, `among`, `globalCardinality`, `nValue`, `atMost`/`atLeast`/`exactly`, `increasing`/`decreasing`, `lexLess`/`lexLessOrEqual`, linear sums |
| **Objectives** | Satisfaction, integer and linear real minimization/maximization (LP/MILP), weighted soft constraints (`minimizeViolations`) |
| **Models** | Named constraints, annotations, source locations, and output projection onto a subset of the variables |

## Solvers and where they run

Every ✅ means that CI runs the real engine there and fails if it is missing or misbehaves.

| Solver (route) | JVM | Node | Browser | Native | Good at |
|---|:---:|:---:|:---:|:---:|---|
| Z3 (`z3/direct`, `z3/wasm`, `z3/native`) | ✅ | ✅ | ✅ | ✅ | Unbounded integers, exact reals, bit-vectors, incremental sessions |
| OR-Tools CP-SAT (`cp-sat/direct`) | ✅ | | | | Combinatorial optimization with native globals |
| Choco (`choco/direct`) | ✅ | | | | Classic CP with reified globals; a propagating constraint store |
| SCIP, HiGHS via OR-Tools (`scip/or-tools`, `highs/or-tools`) | ✅ | | | | Integer models and LP/MILP; real models require explicit numeric tolerance |
| HiGHS (`highs/wasm`, `highs/native`) | | ✅ | | ✅ Linux x64 | LP/MILP and convex QP through Wasm or the C API; real models require explicit numeric tolerance |
| ojAlgo (`ojalgo/direct`) | ✅ | | | | LP/MILP and convex QP/MIQP in pure Java; real models require explicit numeric tolerance |
| MiniZinc: Gecode, Chuffed, CP-SAT, HiGHS, CBC (`*/minizinc`) | ✅ | ✅ Gecode | ✅ Chuffed | | Any solver with a MiniZinc configuration |
| Pure Kotlin (`kotlin/direct`) | ✅ | ✅ | ✅ | ✅ | CDCL SAT, exact finite circuits, rational linear feasibility, exact LP/MILP and convex QP/MIQP |

The JVM solvers are tested on Linux, macOS and Windows, and Z3 Native on Linux, macOS and Windows. The JVM solvers
need no separate installation, because their native libraries come with their Maven dependencies. The MiniZinc
routes need a MiniZinc installation. See [Backend availability](https://kt-misc.github.io/kt-constraints/reference/platform-availability/) for the exact
platform-by-platform evidence.

## How fast is it?

Recorded on 2026-11-26: median milliseconds to solve a fresh instance, setup included, on one Linux x64 host.
These are medium-size (scale 6) instances of the project's route benchmark, with 3 seeds and a 10 s timeout;
every proof matched the known answer.

| Family | JVM CP-SAT | JVM Choco | JVM Z3 | JVM SCIP | JVM HiGHS | JVM Kotlin | Node Z3 Wasm | Node Kotlin | Native Z3 | Native Kotlin |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 28-queens | 149 | 40 | 1064 | 6347 | 3865 | 23 | 4798 | 98 | 1068 | 46 |
| Pigeonhole (infeasible) | 3 | 0 | timeout | timeout | timeout | 0 | timeout | 1 | timeout | 0 |
| Knapsack | 5 | 11 | 39 | 6 | 8 | 1 | 94 | 9 | 40 | 2 |
| Assignment | 17 | 7 | 231 | 1733 | 2345 | 117 | 1761 | 211 | 227 | 155 |
| Job-shop | 8 | 2 | 14 | 10 | 15 | 4 | 39 | 16 | 14 | 6 |
| Single-machine scheduling | 43 | timeout | timeout | timeout | 9930* | 10000* | timeout | timeout | timeout | 10000* |

`*`: some seeds timed out.

Linear and mixed-integer programs with real objectives (scale 16 of the linear families, 30 s timeout):

| Family | JVM Kotlin | JVM Z3 | JVM SCIP | JVM HiGHS | Node Kotlin | Node HiGHS Wasm | Native Kotlin | Native HiGHS |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| Dense LP, 128 columns | 397 | timeout | 69 | 53 | 552 | 194 | 700 | 147 |
| Knapsack, rational profits | 15 | timeout | 7 | 18 | 53 | 12 | 34 | 16 |
| Facility location, 666 columns | 223 | timeout | 33 | 58 | 340 | 68 | 283 | 49 |

Convex quadratic programs, recorded on 2026-12-03 (5 seeds × 3 runs, 30 s timeout; JVM scale 16, Node and Native scale 12):

| Family | JVM Kotlin | JVM ojAlgo | JVM HiGHS | Node Kotlin | Node HiGHS Wasm | Native Kotlin | Native HiGHS |
|---|---:|---:|---:|---:|---:|---:|---:|
| Planted QP | 1147 | 193 | 199 | 923 | 212 | 601 | 106 |
| Least squares | 5446 | 1658 | 1673 | 4543 | 1415 | 3220 | 985 |
| Portfolio | 547 | 217 | 229 | 291 | 191 | 234 | 104 |
| Integer lots (MIQP) | 9371 | 30000* | — | 5092 | — | 3436 | — |

`*`: 3 of 5 seeds timed out; HiGHS takes continuous QPs only.

The pure-Kotlin solver answers exactly; SCIP, HiGHS and ojAlgo work in floating point and take part only when a
numeric tolerance is given.

- **JVM:** CP-SAT is the all-rounder, and the only route that stays flat on scheduling with reified disjunctions.
  Choco is the fastest on satisfaction and assignment. Z3 and the MIP solvers lag on counting arguments and large
  `allDifferent` constraints.
- **Node:** Z3 Wasm pays a fixed cost of about 40 ms per solve. The pure-Kotlin solver is 3–100× faster on every
  family it supports.
- **Native:** the pure-Kotlin solver beats or ties Z3's C API everywhere. Z3 remains the route for models it
  rejects, such as unbounded integer domains.
- `AutoBackend.load()` ranks the routes that can take a model by a recorded per-platform, per-problem-class order
  (for example, CP-SAT first for JVM global constraints, ojAlgo for JVM QPs with a tolerance, Kotlin for MIQPs),
  and falls back to the next route when one fails. Unmeasured classes keep a fixed registration order.
- **MiniZinc routes** add a fixed 240–290 ms on the JVM (process start and flattening) and about 130 ms through
  Node's CLI. They pay off on models that need a specific engine, or a decomposition that MiniZinc does better.

The methodology, all families and scales, the MiniZinc engines, and the selection rules drawn from these numbers
are in the [benchmarks reference](https://kt-misc.github.io/kt-constraints/reference/benchmarks/).

## Three ways to solve

```kotlin
// 1. Batch: one result, or `solutions(model)`, a cold stream of solutions that ends with a completion event.
val result = Z3Backend().withSolver { it.solve(model) }

// 2. Incremental: assert, set a checkpoint, check or optimize, roll back (Kotlin and Z3).
Z3Backend().createSolver().use { solver ->
    solver.openSession(model).use { session ->
        val checkpoint = session.push()
        session.add(x eq 3)
        val check = session.check(assumptions = listOf(flag)) // SATISFIABLE, UNSATISFIABLE (+ unsatCore) or UNKNOWN
        val optimum = session.maximize(x) // objective and assumptions apply to this call only
        session.popTo(checkpoint)
    }
}

// 3. Constraint stores, for logic engines: post constraints, propagate, ask about entailment, undo, fork.
ChocoStore().use { store ->
    val a = store.intVar("a", 1, 5)
    val b = store.intVar("b", 1, 5)
    store.constrain(a lt b)
    val mark = store.mark()
    store.constrain(b le 2)
    store.domain(a)                // propagated to {1}
    store.entails(a eq 1).value    // ENTAILED
    store.undoTo(mark)
}
```

Batch solving, incremental sessions and constraint stores are separate, capability-checked APIs. Incremental
optimization uses the active assertions; Kotlin starts a fresh linear search per call and retains SAT work for
integer objectives with logic or globals. See [incremental sessions](https://kt-misc.github.io/kt-constraints/how-to/incremental-sessions/).
`AutoBackend` is a backend like the others that chooses among the solvers available on the current platform. Ranking
is extensible, and it can try solvers one after another or race several in parallel. See
[Logic engines](https://kt-misc.github.io/kt-constraints/explanation/solving-modes/) for the store API.

## From Java, TypeScript and C

Java code needs no Kotlin receivers, extension functions or coroutines (`:interop-java`, which re-exports the blocking
API of `:solve-blocking`; Kotlin code on the JVM and Native can use that module directly):

```java
ConstraintScope scope = ConstraintScope.empty();
IntVar x = scope.intVar("x", 1, 10);
IntVar y = scope.intVar("y", 1, 10);
scope.add(x.plus(y).eq(10));
scope.add(Expressions.allDifferent(x, y));
try (ChocoBackend backend = new ChocoBackend();
     BlockingSolver solver = BlockingSolver.of(backend)) {
    SolveResult result = solver.solve(scope.buildModel()); // also solveAsync (CompletableFuture) and solutions (Iterator)
    long vx = result.getAssignment().longValueOf(x);       // throws rather than truncates
}
```

TypeScript gets an ES module with generated declarations, `bigint` integers, `Promise`s, `AbortSignal` cancellation
and `for await` over solutions (`:interop-js`):

```ts
import { ModelBuilder, allDifferent, int, loadZ3 } from "@kt-misc/kt-constraints-interop-js";

const builder = new ModelBuilder();
const x = builder.intVar("x", 1n, 10n);
const y = builder.intVar("y", 1n, 10n);
builder.add(x.plus(y).eq(int(10))).add(allDifferent([x, y]));
const backend = await loadZ3();                       // Z3 as WebAssembly, in Node or the browser
const outcome = await backend.createSolver().solve(builder.build());
console.log(outcome.status, outcome.solution?.intValueOf(x));
backend.close();
```

C programs link a shared library with a generated header (`:interop-c`): build a model, call `solve`, and read
results back as exact decimal strings. Solving uses Z3 through its C API. See [the C facade](interop-c/README.md).

Every facade is tested at its real boundary: Java sources compiled by `javac`, the packaged npm module
type-checked by `tsc --strict` and run on Node and Chromium, and a C program compiled by `cc` against the shared
library.

## Getting it

Releases are published on GitHub:

| For | Where |
|---|---|
| Kotlin (JVM, JS, Native) and Java | [GitHub Packages](https://github.com/gciatto?tab=packages&repo_name=kt-constraints) Maven registry, `io.github.gciatto:kt-constraints-*` |
| TypeScript / JavaScript | GitHub Packages npm registry, `@kt-misc/kt-constraints-interop-js` |
| C | `kt-constraints-c-<version>-<target>.zip` for Linux x64, macOS arm64 and Windows x64, attached to each [release](https://github.com/kt-misc/kt-constraints/releases) |

GitHub Packages asks for a token even for public packages: a personal access token with `read:packages`.

```kotlin
repositories {
    mavenCentral()
    maven("https://maven.pkg.github.com/kt-misc/kt-constraints") {
        credentials {
            username = providers.gradleProperty("gpr.user").orNull ?: System.getenv("GITHUB_ACTOR")
            password = providers.gradleProperty("gpr.key").orNull ?: System.getenv("GITHUB_TOKEN")
        }
    }
}
dependencies {
    implementation("io.github.gciatto:kt-constraints-solve-kotlin:<version>") // the example above
    implementation("io.github.gciatto:kt-constraints-solve-auto:<version>") // optional: AutoBackend + default solvers
}
```

```bash
echo '@kt-misc:registry=https://npm.pkg.github.com' >> .npmrc
echo '//npm.pkg.github.com/:_authToken=${GITHUB_TOKEN}' >> .npmrc
npm install @kt-misc/kt-constraints-interop-js
```

[Installation](https://kt-misc.github.io/kt-constraints/how-to/install/) covers Maven, the C library, building from source, and the runtime each solver
needs. Publishing on Maven Central and npmjs is planned.

**Good to know:** not available yet: MiniZinc execution from Kotlin/Native on Windows,
FlatZinc interchange, Gurobi, and propagating constraint stores beyond Choco.

## Modules

| Module | Purpose |
|---|---|
| `:core`, `:model`, `:dsl` | Expressions, domains, global constraints, immutable models, expression operators and the Java `Expressions` facade |
| `:solve`, `:solve-spi` | Solver, session, store and result APIs; the backend contract, capability checks and registry |
| `:solve-z3`, `:solve-cpsat`, `:solve-choco`, `:solve-mip`, `:solve-highs`, `:solve-minizinc` | Solver adapters |
| `:solve-linear` | Shared exact linear-program representation and lowering |
| `:solve-kotlin` | Pure-Kotlin solver, on every platform |
| `:solve-auto` | `AutoBackend`: default solvers per platform, fallback and race strategies |
| `:solve-blocking` | Blocking solver, stream, session and store wrappers for the JVM and Native; `CompletableFuture`s on the JVM |
| `:interop-java`, `:interop-js`, `:interop-c` | Java number conversions plus `:solve-blocking`; ES module with TypeScript declarations; C shared library |
| `:test-core`, `:test-solve` | Shared contract suites that every backend must pass |

## Building and contributing

```bash
./gradlew check --parallel --continue          # all platforms available on this host
./gradlew jvmTest jsTest --parallel --continue # the quick loop
./gradlew :documentation:assembleSite          # docs site (needs `pip install mkdocs-material`)
```

Start with [Architecture](https://kt-misc.github.io/kt-constraints/explanation/architecture/) and [Contributing](CONTRIBUTING.md). Kt-Constraints is independent
of [2p-Kt](https://github.com/tuProlog/2p-kt), although it follows that project's conventions.

## License

[Apache License 2.0](LICENSE).
