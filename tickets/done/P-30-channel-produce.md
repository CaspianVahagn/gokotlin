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
- [x] a receive blocked on an empty channel unwinds when the scope is cancelled; no goroutine leaks (counted)
- [x] `produce` closes its channel at the end of the block; a failing producer cancels the scope
- [x] the generated send is a ctx-aware `select`, readable; non-suspend `Chan` behaviour of S5-06 unchanged (`chan_basic`, `chan_select` still pass)
- [x] Q154 resolved in docs/open-questions.md
- [x] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [x] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
`Channel<Dog>` is not a `ReceiveChannel<Animal>` (invariant, ADR-0029 section 6). Unit element: `struct{}`.

## Completion note
- Date: 2026-12-03
- Summary: `stdlib/src/kotlinx/coroutines/channels/Channels.kt`: `SendChannel`, `ReceiveChannel`, `Channel` (invariant interfaces; `RENDEZVOUS` 0, `BUFFERED` 64, `UNLIMITED` / `CONFLATED` are `@Deprecated(ERROR)`), factory `Channel<E>()` / `Channel<E>(n)` (`make($R, n)`), suspend `send` / `receive` / `receiveCatching`, `trySend` / `tryReceive`, `close()` (Boolean), `ChannelResult`, `ChannelIterator` (`for (x in ch)` is the iterator loop), `ClosedReceiveChannelException` / `ClosedSendChannelException`, `produce`, `ProducerScope`, inline `consumeEach`, `asGo()` / `asChannel()` (identity). `rt/channel.go` (+ `channel_test.go`): `Send`, `Receive` (the ctx-aware `select`), `ReceiveCatching`, `TryReceive`, `TrySend`, `CloseChannel`, `ChannelIterator`, `ProducerScope`, `Produce`; `rt.Async` takes a `scoper` so a producer scope is a scope. Compiler: `TypeMapper` (`CHANS` + `channelHelperType`, the two exceptions in `COROUTINE_EXCEPTIONS`), `IrToGo` (`exprAs` converts `ProducerScope` to `CoroutineScope` / channel; the `is` / `as` channel diagnostic text). Goldens `channels` (pipeline of two `produce`, `consumeEach`, closed-channel exceptions, `try*`, a blocked receiver and sender cancelled, failing producer, `Chan` / `Channel` identity, `Chan<Unit>`, counted goroutines: "no leak: true"), `channel_variance_unsupported` (type mismatch, `UNLIMITED`, `CONFLATED`), `channel_direction_unsupported` (`is` / `as`; a separate case because the frontend's errors stop the backend's diagnostics).
- Deviations from ticket/spec (+ ADR link): send / receive are rt helpers, not an inline `select` (ADR-0029 amendment P-30 gives the reason); `produce` leaves the channel open when the producer fails (ADR amendment, Q273); `Channel` has no `close(cause)`, `cancel`, `isClosedFor*`, `actor`, broadcast (Q270); `ChannelResult` subset (Q272); `ProducerScope` is a struct, converted at calls (Q271).
- Findings / open questions added to docs/open-questions.md: Q270-Q273; Q154 resolved (invariant).
- Docs: `docs/dialect.md` section "Coroutines: `Channel`, `produce` (P-30)" and the note at `Chan`; ADR-0029 amendment.
- Verification: `goldenTest -Pcase=channels --rerun-tasks` 5 times PASS (also `channel_variance_unsupported`, `channel_direction_unsupported`); `chan_basic`, `chan_select`, `structured` and every other existing `.go` unchanged (`./gradlew check :stdlib:checkStdlib :cli:test e2eTest`: BUILD SUCCESSFUL, goldenTest 247 passed, e2e 5 passed); `cd rt && gofmt -l . && go vet ./... && go test -race ./... && go test -race -count=50 -run 'Chan|Channel|Flow|Produce' ./...`: pass (goroutine counts before/after in `TestChannelBlockedOperationsUnwindOnCancel`, `TestProduce`, `TestProduceFailureCancelsTheScope`); `./gradlew -PideProbe :ide-golden-channels:compileKotlin`: no `e: file:` line (the `ClosedRange` failure as expected).
