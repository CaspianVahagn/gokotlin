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
- [ ] golden `flow` passes under `-race`; the generated operators are plain closures (no reflection, no `any`)
- [ ] cold: the flow body runs once per `collect`
- [ ] a `take(n)` upstream `finally` block runs
- [ ] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [ ] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
Why not `iter.Seq`: `emit` is a suspend function and needs the collector's context. Sentinel panic must not be mistaken for a user exception (own non-Throwable type, recovered only by `take`).
