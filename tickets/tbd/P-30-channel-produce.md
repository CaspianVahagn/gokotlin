# P-30 · `Channel<T>` over Go channels, `produce`, `consumeEach`, Q154 variance decision

| Field | Value |
|---|---|
| Stage / WP | S7.5 (plan) |
| Depends on | P-28, P-31 |
| Route | scout |
| Spec | docs/adr/0029-coroutines-on-goroutines.md (section 6) |

## Goal
Kotlin-semantics `Channel` / `SendChannel` / `ReceiveChannel` on `chan T` with ctx-aware operations, and the Q154 decision implemented.

## Scope
- in: `Channel<T>(capacity)` (rendezvous, n, BUFFERED), suspend `send` / `receive` / `receiveCatching`, `trySend` / `tryReceive`, `close`, `ClosedReceiveChannelException` / `ClosedSendChannelException`, `for (x in channel)` in suspend functions, `produce`, `consumeEach`, `asGo()` / `asChannel()`, diagnostics for `UNLIMITED` / `CONFLATED` and for `is` / `as` on direction types; Q154 closed in dialect.md (invariant); `Chan<Unit>` = `chan struct{}` verified
- out: `actor`, broadcast channels, `select` itself (P-31)

## Deliverables
- `stdlib/src/kotlinx/coroutines/channels/*.kt`, `rt/channel.go`
- golden `channels` (S7.5: pipeline with produce and consumeEach, cancellation of a blocked sender and receiver, closed-channel exceptions), `channel_variance_unsupported` (diagnostics)

## Acceptance criteria
- [ ] a receive blocked on an empty channel unwinds when the scope is cancelled; no goroutine leaks (counted)
- [ ] `produce` closes its channel at the end of the block; a failing producer cancels the scope
- [ ] the generated send is a ctx-aware `select`, readable; non-suspend `Chan` behaviour of S5-06 unchanged (`chan_basic`, `chan_select` still pass)
- [ ] Q154 resolved in docs/open-questions.md
- [ ] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [ ] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
`Channel<Dog>` is not a `ReceiveChannel<Animal>` (invariant, ADR-0029 section 6). Unit element: `struct{}`.
