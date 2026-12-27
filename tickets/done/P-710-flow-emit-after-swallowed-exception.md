# P-710 · A flow body that swallows an exception and emits again: operators in between, and an exception of the collector

| Field | Value |
|---|---|
| Stage / WP | S7, 0.21.0-alpha |
| Depends on | P-702 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
A flow body that swallows an exception of `emit` and emits again behaves as on the JVM, without a cost for every `emit`.

## Evidence
Left by P-702, 2026-12-27 (probe `p702/a` of the triage). Both are silently different.

1. `flow { try { emit(1) } catch (e: Exception) { }; emit(2) }.map { println("map $it"); it }.first()`: the JVM throws in the second `emit` of the body, gokt runs the lambda of `map` (`filter`, `onEach`) once more for 2 and throws at `first`.
2. `flow { try { emit(1) } catch (e: Exception) { }; emit(2) }.collect { println(it); if (it == 1) error("x") }`: the JVM throws `IllegalStateException` (`Flow exception transparency is violated`) in the second `emit`, gokt lets it through.

## Scope
- in: the two cases
- out: programs without a swallowed exception must not get slower. Measured by P-702 for a flag per `emit` in `rt.NewFlow`: 8.8 ns to 11.3 ns for an `emit` (a `defer` 18.8, a comparison of contexts 12.4), a flow of one element 15.3 to 18.9 ns.

## Acceptance criteria
- [x] Goldens with the output of JVM Kotlin for what is fixed
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
The compiler sees whether a `flow { }` body has a `try` with a `catch` or `finally` around an `emit`: only such a body needs the check.

## Completion note
- Date: 2026-12-27
- Summary: `lower/CheckedEmitLowering.kt` follows the body of every flow in the order of execution and finds the ones in which an `emit` may come after one that has thrown (a `catch`, a `finally` that emits or jumps, `runCatching`, `withTimeoutOrNull`; also in functions of the program and of libraries, local functions, function values, objects that keep the collector). Only these are `rt.NewFlow(rt.CheckedEmit(...))`, whose `emit` remembers what it threw and refuses every later element with Kotlin's exception, message included.
- `emitAll` is not offered by the dialect; `other.collect { emit(it) }` is covered.
- Deviations: none. A `catch` or `finally` after which nothing is emitted (it throws again, it only cleans up, the last `emit`) needs no check and keeps its Go.
- Limit (docs/dialect.md): a library is compiled without the program, so its own flow or function that runs a catching function value or object of the program is not seen.
- Findings: none.
- Verification: probes against JVM Kotlin (`p710/a`, `b`, `c`, also `--prod`); goldens `flow_emit_after_catch`, `flow_emit_after_catch_shapes`, `flow_emit_after_catch_values`, `flow_emit_after_catch_library` (new); `TestCheckedEmit`, `TestTrimIndent` in `rt`.
- Changed golden: `flow_stop_swallowed` (four bodies that emit again), same output.
