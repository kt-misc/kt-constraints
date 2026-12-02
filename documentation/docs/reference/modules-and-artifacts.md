# Modules and artifacts

All modules below are included by `settings.gradle.kts`. Publication eligibility comes from `publishedModules` in the root `build.gradle.kts`; it does not establish that a particular version has already been released.

“Portable” means JVM, JavaScript and the declared Native targets: `linuxX64`, `mingwX64`, `macosArm64`, `iosArm64` and `iosSimulatorArm64`. Target declarations do not establish engine availability: see [Platform availability](platform-availability.md).

| Gradle module | Purpose | Platforms | Maven publication | Maven coordinate (without version) |
|---|---|---|---|---|
| `:core` | Immutable expressions with their operators, sorts, exact numbers, domains and global nodes | Portable | Yes | `io.github.gciatto:kt-constraints-core` |
| `:model` | Model snapshots, metadata, objectives and ConstraintScope | Portable | Yes | `io.github.gciatto:kt-constraints-model` |
| `:dsl` | Kotlin modelling helpers (sums, counting, globals, automata) and the Java `Expressions` static facade | Portable | Yes | `io.github.gciatto:kt-constraints-dsl` |
| `:solve` | Batch, stream, session, store and result APIs | Portable | Yes | `io.github.gciatto:kt-constraints-solve` |
| `:solve-spi` | Backend/compiler SPI, support, registry, ranking and managed lifecycle | Portable | Yes | `io.github.gciatto:kt-constraints-solve-spi` |
| `:solve-z3` | Z3 Java, JS Wasm and Native C API adapters | Portable; runtime varies | Yes | `io.github.gciatto:kt-constraints-solve-z3` |
| `:solve-choco` | Choco batch solver and propagating ChocoStore | JVM | Yes | `io.github.gciatto:kt-constraints-solve-choco` |
| `:solve-cpsat` | Direct OR-Tools CP-SAT adapter | JVM | Yes | `io.github.gciatto:kt-constraints-solve-cpsat` |
| `:solve-mip` | MIP lowering; SCIP and HiGHS through OR-Tools | Portable IR; JVM execution | Yes | `io.github.gciatto:kt-constraints-solve-mip` |
| `:solve-ojalgo` | ojAlgo floating-point LP/MILP and convex QP/MIQP adapter | JVM only | Yes | `io.github.gciatto:kt-constraints-solve-ojalgo` |
| `:solve-linear` | Exact linear programs of models, exact checking of floating-point answers | Portable | Yes | `io.github.gciatto:kt-constraints-solve-linear` |
| `:solve-minizinc` | MiniZinc compiler/decoder and runtime adapters | Portable IR; JVM, JS and Linux/macOS Native execution | Yes | `io.github.gciatto:kt-constraints-solve-minizinc` |
| `:solve-auto` | `AutoBackend`: automatic selection over the default routes, fallback/race strategies | Portable | Yes | `io.github.gciatto:kt-constraints-solve-auto` |
| `:solve-kotlin` | Pure-Kotlin solver and incremental sessions | Portable | Yes | `io.github.gciatto:kt-constraints-solve-kotlin` |
| `:solve-blocking` | `BlockingSolver`, `BlockingSolutionStream`, `BlockingSession`, `BlockingStore`; `CompletableFuture` variants on the JVM | JVM and Native (no JavaScript) | Yes | `io.github.gciatto:kt-constraints-solve-blocking` |
| `:solve-flatzinc` | Reserved module; no backend implementation | Portable declarations only | No | — |
| `:solve-highs` | Direct HiGHS routes: C API loaded at run time, and the `highs` Wasm module | Native and JS execution | Yes | `io.github.gciatto:kt-constraints-solve-highs` |
| `:interop-java` | Java number conversions; re-exports `:solve-blocking` | JVM | Yes | `io.github.gciatto:kt-constraints-interop-java` |
| `:interop-js` | Exported ES module with generated TypeScript declarations | JS | Yes | `io.github.gciatto:kt-constraints-interop-js` |
| `:interop-c` | Generated C header and shared library | Native desktop libraries | No | — |
| `:test-core` | Shared representation test utilities | Portable | No | — |
| `:test-solve` | Solver, session, store and differential contracts; benchmark catalogue | Portable | No | — |
| `:documentation` | Site and aggregated API documentation | Build tasks | No | — |

Multiplatform Maven publications also have platform variants, for example `io.github.gciatto:kt-constraints-core-jvm`. Kotlin Multiplatform resolves these from the unsuffixed coordinate. Modules using the Kotlin/JVM plugin use the unsuffixed artifact name. `:solve-ojalgo` uses the multiplatform layout with only a JVM target: its unsuffixed coordinate supplies metadata, and `kt-constraints-solve-ojalgo-jvm` supplies the JVM JAR, as with `:solve-mip`.

The npm facade is published to GitHub Packages as `@kt-misc/kt-constraints-interop-js`. The optional npmjs publication uses `kt-constraints-interop-js`. No other module has a separately published npm facade.

The C release assets are `kt-constraints-c-<version>-<target>.zip`, containing the library and generated header for `linuxX64`, `macosArm64` or `mingwX64`. They are not Maven publications.

See [Install](../how-to/install.md) and [Release](../how-to/contributing/release.md) for repositories and publication gates.
