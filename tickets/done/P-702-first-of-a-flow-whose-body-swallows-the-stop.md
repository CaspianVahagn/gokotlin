# P-702 · `first()` of a flow whose body catches `Exception` around `emit` returns the last value

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`first()` returns the first value also when the flow body swallows the stop.

## Evidence
Found by the triage of Q275, 2026-12-27. **Silently wrong.**

```kotlin
val f = flow { for (i in 1..4) try { emit(i) } catch (e: Exception) { println("swallowed") } ; println("body end") }
println(f.first()) // JVM 1, gokt 4
```

The lines `swallowed` are as on the JVM; each later `emit` sets the result of `first` again.

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin: `first()`, and `take(n)` with such a body (right today)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `rt/flow.go`: `FlowFirst` keeps the first value; an element emitted after the stop of `FlowFirst` / `FlowTake` throws Kotlin's `IllegalStateException` (`Flow exception transparency is violated: ...`); the caught stop is an `AbortFlowException` (a `CancellationException`) with Kotlin's message.
- Limits, ticket P-710: the lambdas of `map` / `filter` / `onEach` between such a body and `first` / `take` run once more; an `emit` after a swallowed exception of the collector is let through. The check for both is a flag per `emit` in `rt.NewFlow`, measured 8.8 to 11.3 ns per `emit`: not taken, programs must not get slower.
- Deviations: `firstOrNull` of a flow does not exist in gokotlin, so there is nothing to check.
- Findings: Q275 closed.
- Verification: probe against JVM Kotlin (117 lines, also `--prod`); golden `flow_stop_swallowed` (new), `TestFlowEmitAfterTheStop`; `go vet`, `go test` in `rt`.
