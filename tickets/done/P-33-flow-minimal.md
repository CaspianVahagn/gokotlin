# P-33 · Minimal cold `Flow`: `flow { emit }`, `collect`, `map`, `filter`, `take`, `onEach`, `toList`, `first`, `launchIn`

| Field | Value |
|---|---|
| Stage / WP | S7.7 (plan) |
| Depends on | P-28 |
| Route | scout |
| Spec | docs/adr/0029-coroutines-on-goroutines.md (section 9) |

## Goal
A function-based cold `Flow<T>` with inline operators, in the style of ADR-0023.

## Scope
- in: `Flow<T>` = `func(ctx, emit func(ctx, T))`, `flow { }`, `FlowCollector.emit`, `collect`, operators `map`, `filter`, `onEach`, `take`, `drop`, `transform`, `toList`, `first`, `count`, `flowOn` (identity), `launchIn`, `asFlow` for lists; early stop of the upstream (`take`) by an rt sentinel
- out: `SharedFlow`, `StateFlow`, `channelFlow`, `buffer`, `combine`, `zip`, `catch` / `retry` operators (list in a follow-up if wanted)

## Deliverables
- `stdlib/src/kotlinx/coroutines/flow/*.kt`, `rt/flow.go`
- golden `flow` (S7.7: operators chain, exception in the collector reaches the producer, `take` stops the producer, cancellation of a collecting coroutine)

## Acceptance criteria
- [x] golden `flow` passes under `-race`; the generated operators are plain closures (no reflection, no `any`)
- [x] cold: the flow body runs once per `collect`
- [x] a `take(n)` upstream `finally` block runs
- [x] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [x] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
Why not `iter.Seq`: `emit` is a suspend function and needs the collector's context. Sentinel panic must not be mistaken for a user exception (own non-Throwable type, recovered only by `take`).

## Completion note
- Date: 2026-12-03
- Summary: `stdlib/src/kotlinx/coroutines/flow/Flow.kt`: `Flow<T>` (Go `rt.Flow[T]` = `func(ctx, emit func(ctx, T))`), `FlowCollector<T>` (the `emit` function), `flow { }`, `collect { }` / `collect()`, inline `map`, `filter`, `onEach`, `transform`, `toList`, `count`, `launchIn`, `asFlow` (List), `flowOn` (identity), and `take`, `drop`, `first` as rt functions. `rt/flow.go` (+ `flow_test.go`): `Flow`, `NewFlow` (the emit checks the cancellation), `FlowTake`, `FlowDrop`, `FlowFirst`, `FlowCollect`, the private `*flowAbort` sentinel (per collection, recovered only by the operator that raised it, upstream `finally` runs). `TypeMapper.flowType`. Golden `flow`: operator chain, cold body (runs once per collect), `take` / `first` stop an endless producer and its `finally` runs, exception in the collector reaches the body, cancellation of a collector of a flow that never suspends, `launchIn`, argument errors.
- Deviations from ticket/spec (+ ADR link): `take`, `drop`, `first` are rt functions, not inline Kotlin (they need the stop; an inline `drop` left `require(1 >= 0)` as dead code in the output), ADR-0029 amendment P-33; `Flow` is invariant, the list of missing operators is Q274; the sentinel is a non-Throwable as the ticket says, so `catch (e: Exception)` around `emit` swallows it like Kotlin's AbortFlowException (Q275).
- Findings / open questions added to docs/open-questions.md: Q274, Q275.
- Docs: `docs/dialect.md` section "Coroutines: minimal cold `Flow` (P-33)"; ADR-0029 amendment.
- Verification: `goldenTest -Pcase=flow --rerun-tasks` 5 times PASS; the generated operators are plain closures (`rt.NewFlow(func(ctx, this func(ctx, T)) { up(ctx, func(ctx, v T) { … }) })`, no `any`, no reflection); full gate as for P-30 BUILD SUCCESSFUL; `go test -race -count=50 -run 'Flow'` pass; `-PideProbe :ide-golden-flow:compileKotlin`: no `e: file:` line.
