# :interop-java

Java entry points; no Kotlin receivers, extension functions or `suspend` calls are needed. This artifact holds
`JavaNumbers` (package `io.github.gciatto.ktconstraints.interop`) and re-exports
[`:solve-blocking`](../solve-blocking/README.md), whose `BlockingSolver`, `BlockingSolutionStream`, `BlockingSession`
and `BlockingStore` live in `io.github.gciatto.ktconstraints.solve.blocking`.

- **Modelling:** `ConstraintScope` as in Kotlin, with operators as instance methods of the expressions
  (`x.plus(y).eq(10)`, `x.lt(y).and(p)`, `p.not()`, ...) and helpers such as `sum` and `allDifferent` from the static facade
  `io.github.gciatto.ktconstraints.dsl.Expressions`.
- **Solving:** `BlockingSolver.of(backend)` owns one solver and offers `solve` (blocking), `solveAsync`
  (`CompletableFuture`; cancelling it cancels the search) and `solutions` (a closeable `Iterator` of solutions,
  then one `SolveCompleted`). Closing it cancels pending futures and open streams. It never closes the backend:
  backends are `AutoCloseable`, so open them in the same try-with-resources statement. `AutoBackends.loadAutoBackend()` (from
  `:solve-auto`) loads every route bundled for the JVM without suspending.
- **Numbers** stay exact. Model integers are kt-math `org.gciatto.kt.math.BigInteger`s, but primitives work where
  they fit: `scope.intVar("x", 1, 10)`, `x.plus(3)`, and `assignment.longValueOf(x)` / `intValueOf(x)`,
  which throw `ArithmeticException` rather than truncate. kt-math's `JvmUtils.toKotlin` / `JvmUtils.toJava` convert
  `java.math.BigInteger` both ways, and `JavaNumbers.rational` converts `BigDecimal` to `Rational` exactly; `Rational.parse("0.1")` also reads decimals exactly. Real expressions offer the
  same methods (`plus`, `times(rational)`, `le`, ...), and mix with integer ones (`x.plus(y)`). `double` and `float`
  arguments denote the decimal they are written as: `y.le(0.1)` is exactly `y ≤ 1/10`, never a binary approximation.

```java
ConstraintScope scope = ConstraintScope.empty();
IntVar x = scope.intVar("x", 1, 10);
IntVar y = scope.intVar("y", 1, 10);
scope.add(x.plus(y).eq(10));
scope.add(Expressions.allDifferent(x, y));
try (ChocoBackend backend = new ChocoBackend();
     BlockingSolver solver = BlockingSolver.of(backend)) {
    SolveResult result = solver.solve(scope.buildModel());
    long vx = result.getAssignment().longValueOf(x);
}
```

The executable reference is `src/test/java/.../JavaUsage.java`, compiled by `javac` and run against Choco, CP-SAT,
Z3, SCIP and HiGHS.

Incremental sessions (`BlockingSolver.openSession`) return a `BlockingSession` with `add`, `push`, `popTo`, and
blocking `check` or future-based `checkAsync`, both taking optional assumptions and a timeout. Only routes with
incremental sessions (Z3) open one; others throw `UnsupportedOperationException` instead of re-solving.

Constraint stores (`BlockingStore.of(new ChocoStore())`, or `BlockingStore.of(SatisfiabilityStore.of(solver))` over
Z3) post, mark, undo, fork, and answer entailment and explanations, blocking or through `CompletableFuture`s. See
[solving modes](https://kt-misc.github.io/kt-constraints/explanation/solving-modes/).
