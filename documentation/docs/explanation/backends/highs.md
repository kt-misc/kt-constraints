# HiGHS C API and Wasm

`:solve-highs` (artifact `kt-constraints-solve-highs`) provides two direct HiGHS routes. They share exact
`LinearProgram` lowering and answer validation, while execution uses platform bindings.

| Route | Entry point | Runtime |
|---|---|---|
| `highs/native` | `HighsNativeBackend(libraryPath)` | HiGHS shared library loaded through its C API |
| `highs/wasm` | `HighsJsBackend.load()` | Asynchronously initialized `highs` npm Wasm module |

These differ from [HiGHS through OR-Tools](or-tools-mip.md) on JVM and [HiGHS through MiniZinc](minizinc.md).
Kotlin/JS can load the Wasm backend directly; the TypeScript facade has no HiGHS loader.

## Models and evidence

Both descriptors declare `SATISFACTION`, `OPTIMIZATION`, `INTEGER_ARITHMETIC`, `REAL_ARITHMETIC` and
`FLOATING_POINT_REALS`, plus continuous convex quadratic optimization. They accept conjunctions of affine
relations with integer or real linear objectives, and convex quadratic objectives over continuous columns.
Mixed-integer quadratic objectives, reified relations, globals, bit-vectors, products in constraints and integer
domains with holes are rejected. They offer neither
exhaustive enumeration nor incremental sessions or stores. Streams expose at most one returned incumbent and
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
Only one HiGHS library path can be loaded per process. Native execution runs on an IO thread and uses HiGHS
simplex/IPM/MIP interrupt callbacks for cancellation. The provisioned HiGHS 1.12.0 continuous-QP solver does
not invoke those callbacks: a direct 2,500-column QP probe ran to its five-second time limit with zero callback
invocations. Native continuous-QP cancellation and closure therefore wait for the engine call to return; use a
finite timeout to bound that call. Prompt cancellation for that family remains unresolved.

On Node, each Wasm solve owns a `worker_threads` worker. It receives structured numeric data and initializes its
own HiGHS module; source-model decoding and validation remain on the caller. The engine receives `time_limit`,
and an outer coroutine deadline also covers worker startup. Cancellation or close terminates the worker;
the suspended run waits for its termination acknowledgement before releasing ownership. This adds worker startup
cost to each solve and requires Node package resolution for `highs`.

In browsers, the npm module still runs synchronously on the JavaScript thread. Its engine time limit bounds
search, but coroutine cancellation, close and UI events cannot run until control returns to the event loop.
Use a finite `SolveOptions.timeoutMillis`; a null timeout leaves that browser call unbounded. The adapter does
not supply a browser worker bundle or an asset-loading protocol for the npm package. Neither direct route has
the mandatory constructor limit of the OR-Tools wrapper. Both set relative and absolute MIP gaps to zero.

## Native test provisioning

`./gradlew :solve-highs:extractHighsNative` extracts the host library from the pinned OR-Tools Maven runtime
artifact. `:solve-highs:linuxX64Test` and `:solve-auto:linuxX64Test` depend on extraction and set
`KT_CONSTRAINTS_HIGHS_LIBRARY` automatically, following the Z3 Native test setup. The test task checks that the
real-engine report was produced, so an unavailable library cannot silently remove contract coverage.
The corresponding macOS Arm64 and Windows x64 tasks use their matching runtime artifacts.

On Linux the library is `solve-highs/build/highs-native/linuxX64/libhighs.so.1`. The pinned OR-Tools
9.15.6755 artifact reports HiGHS **1.12.0**. Its `ldd` dependencies on the verified Linux host are only system
libraries (`libpthread`, `libstdc++`, `libm`, `libgcc_s`, `libc` and the dynamic loader); no sibling library is
needed there. Extraction retains the artifact's siblings for hosts whose library loader needs them. Applications
must still provision their own library or explicitly point to the extracted test library; extraction is test setup,
not an application installation step.

Automatic defaults try these routes after Kotlin and before Z3 on JS and Native. JS loading omits a module that
fails initialization. Runtime availability and model support still apply separately. See [selection](selection.md),
[configuration](../../reference/configuration.md), [platform coverage](../../reference/platform-availability.md)
and [recorded benchmarks](../../reference/benchmarks.md).
