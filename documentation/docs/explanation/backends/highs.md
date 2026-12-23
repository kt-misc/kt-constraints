# HiGHS C API and Wasm

`:solve-highs` (artifact `kt-constraints-solve-highs`) provides three direct HiGHS routes. They share exact
linear and quadratic lowering and answer validation, while execution uses platform bindings.

| Route | Entry point | Runtime |
|---|---|---|
| `highs/direct` | `HighsDirectBackend(libraryPath)` | HiGHS C API through JNA on JVM |
| `highs/native` | `HighsNativeBackend(libraryPath)` | HiGHS shared library loaded through its C API |
| `highs/wasm` | `HighsJsBackend.load()` | Asynchronously initialized `highs` npm Wasm module |

These differ from [HiGHS through OR-Tools](or-tools-mip.md) on JVM and [HiGHS through MiniZinc](minizinc.md).
Kotlin/JS can load the Wasm backend directly; the TypeScript facade has no HiGHS loader.

## Models and evidence

All descriptors declare `SATISFACTION`, `OPTIMIZATION`, `INTEGER_ARITHMETIC`, `REAL_ARITHMETIC` and
`FLOATING_POINT_REALS`, plus continuous convex quadratic optimization. They accept conjunctions of affine
relations with integer or real linear objectives, and convex quadratic objectives over continuous columns.
Mixed-integer quadratic objectives, reified relations, globals, bit-vectors, products in constraints and integer
domains with holes are rejected. Incremental sessions retain assertions and solve each snapshot with a fresh
engine. They offer neither exhaustive enumeration nor stores. Streams expose at most one returned incumbent and
then completion, rather than live improvements from HiGHS.

Real models require explicit `SolveOptions.numericTolerance`. Without it they are rejected, including during
automatic selection. Integer-only programs can run without this consent and must satisfy their rows exactly
after decoding. Strict real inequalities are rejected. Numerical bounds and proof statuses come from HiGHS;
these routes do not return rational proof certificates. Any other engine status (not optimal, infeasible,
unbounded, time limit or interrupt) yields `FEASIBLE` with `SOLVER_FAILURE` when the incumbent passes the exact
row check, and `UNKNOWN` otherwise; it never claims optimality. See
[solve LP and MILP models](../../how-to/linear-programs.md) for exact examples, tolerance consent and result
interpretation.

## Runtime and limits

Native uses `KT_CONSTRAINTS_HIGHS_LIBRARY`, an explicit constructor path, or the platform loader name
(`libhighs.so`, `libhighs.dylib`, `libhighs.dll`). Availability loads the library; it does not install one.
The JVM C API route uses an explicit constructor path or `KT_CONSTRAINTS_HIGHS_LIBRARY`, otherwise it extracts
HiGHS and sibling libraries from the pinned OR-Tools runtime jar. Supported bundled hosts are Linux x64, macOS
Arm64 and Windows x64. Missing resources or load failures produce an unavailable result with a reason.
Only one HiGHS library path can be loaded per process. JVM and Native execution run on IO threads and register
simplex, IPM and MIP interrupt callbacks. HiGHS 1.16 adds a QP interrupt callback, which both bindings register
when supported. Bundled HiGHS 1.12 lacks it: continuous QP cancellation and closure wait for the engine call to
return, so use a finite timeout to bound that call. The QP interruption tests report cancellation and closure as
unsupported on 1.12, while retaining timeout coverage; all run with 1.16.

Solve deadlines include exact model translation and adapter setup. An exhausted budget returns
`UNKNOWN`/`TIMEOUT` without running the engine. Diagonal Hessians use exact sign classification without a dense
matrix, and each solve builds its quadratic program once.

On Node, each Wasm solve owns a `worker_threads` worker. It receives structured numeric data and initializes its
own HiGHS module; source-model decoding and validation remain on the caller. The engine receives `time_limit`,
and an outer coroutine deadline also covers worker startup. Cancellation or close terminates the worker;
the suspended run waits for its termination acknowledgement before releasing ownership. This adds worker startup
cost to each solve and requires Node package resolution for `highs`.

In browsers, the npm module still runs synchronously on the JavaScript thread. Its engine time limit bounds
search, but coroutine cancellation, close and UI events cannot run until control returns to the event loop.
Use a finite `SolveOptions.timeoutMillis`; a null timeout leaves that browser call unbounded. The adapter does
not supply a browser worker bundle or an asset-loading protocol for the npm package. None of these direct routes has
the mandatory constructor limit of the OR-Tools wrapper. All set relative and absolute MIP gaps to zero.

## Native test provisioning

`./gradlew :solve-highs:provisionHighsNative` downloads HiGHS **1.16.0** for the host (Linux x64, macOS Arm64 or
Windows x64) from the JuliaBinaryWrappers releases, together with the runtime libraries it loads from beside itself
(libblastrampoline everywhere, zlib on macOS and Windows, the GCC runtime on Windows), and checks each archive's
SHA-256. The Native and JVM tests of `:solve-highs` and `:solve-auto` depend on it and set
`KT_CONSTRAINTS_HIGHS_LIBRARY` to `solve-highs/build/highs-native/<target>/lib/libhighs.so.1.16.0`
(`lib/libhighs.dylib` on macOS, `bin/libhighs.dll` on Windows), unless that variable is already set. The Native test
task checks that the real-engine report was produced, so an unavailable library cannot silently remove contract
coverage. Provisioning is test setup, not an application installation step.

On the JVM, `highs/direct` falls back to the HiGHS **1.12.0** that the pinned OR-Tools 9.15.6755 runtime bundles when
`KT_CONSTRAINTS_HIGHS_LIBRARY` is unset; that version cannot interrupt a running QP. A configured library shares its
`libhighs` soname with OR-Tools' copy, so the route first loads OR-Tools' native libraries, binding their HiGHS, and
then opens its own library with local symbol scope; both versions then coexist in one process on Linux and Windows.
macOS merges C++ weak symbols across libraries even in local scope, so a second HiGHS would run parts of OR-Tools'
version: there, `highs/direct` reports any library other than OR-Tools' bundled one as unavailable.

Automatic defaults register `highs/direct` after `highs/or-tools` on JVM, and the Wasm and Native routes after
Kotlin and before Z3 on their platforms. Benchmark orders then rank them per class: Native HiGHS leads Native LP and continuous QP, and `highs/direct` follows ojAlgo for JVM continuous QP. JS loading omits a module that
fails initialization. Runtime availability and model support still apply separately. See [selection](selection.md),
[configuration](../../reference/configuration.md), [platform coverage](../../reference/platform-availability.md)
and [recorded benchmarks](../../reference/benchmarks.md).
