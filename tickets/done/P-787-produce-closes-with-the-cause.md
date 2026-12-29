# P-787 · A failing `produce` closes its channel with the cause

| Field | Value |
|---|---|
| Stage / WP | S7, after 0.21.0-alpha |
| Depends on | — |
| Route | major |
| Spec | ADR-0029 section 6, Q273 |

## Goal
A consumer in a scope that the failure of the producer does not cancel gets the exception of the producer, as in Kotlin, and never waits for ever.

## Evidence
Q273, decided in P-30 for a fixed order. JVM Kotlin (2026-12-28) for a consumer outside the scope of the producer:

```kotlin
val owner = launch { try { coroutineScope { ch = produce { send(1); error("boom") } } } catch (e: IllegalStateException) { println("owner ${e.message}") } }
// outside of it: for (x in ch) println("got $x")   ->   got 1, then IllegalStateException: boom
```

`rt.Produce` (`rt/channel.go`) closed the channel only when the producer ended without a failure. Shown with 0.22.0-alpha: the consumer prints `got 1` and then waits for ever (Go ends the program with "all goroutines are asleep", because nothing else runs).

## Scope
- in: the cause of a closed channel (`receive`, `for`, `receiveCatching`, `consumeEach`), for `produce` and `close(cause)`; a consumer in the scope of the producer still sees the cancellation first, or the same exception
- out: the raw `Chan`

## Acceptance criteria
- [x] The program prints what JVM Kotlin prints, normal and `--prod`, also with `-race` and many runs; golden
- [x] nats-gokt and gokt-mqqt: benchmarks within ±0.05 (by the machine code: neither uses coroutine channels, `gen/` is unchanged and both binaries have the same functions of the same sizes)
- [x] Definition of Done (CLAUDE.md) satisfied, except the docs site (text in the report)

## Completion note
- Date: 2026-12-29
- Summary: `rt.Produce` always closes its channel, with the exception of the coroutine when it failed, was cancelled or never started. `close(cause)` and `ChannelResult.exceptionOrNull()` are declared. A Go channel has no room for the cause, so `rt/closecause.go` keeps it beside the channel, by its address, with a weak pointer and a cleanup; only an operation that has found the channel closed looks there. The generated code of existing programs is unchanged.
- The order of Q273 holds: the failure cancels the scope before the channel is closed, and a cancelled receiver that finds a cause throws its cancellation, on every run.
- Also corrected, the same cause: the channel of a cancelled `produce` was closed like a finished one, so a consumer outside took a part of the elements for all (silently wrong); a `produce` in a scope that was cancelled before never closed its channel; a `supervisorScope` printed the failure that the channel delivers.
- Deviations: ADR-0029 is amended (section 6 left the channel open). A consumer in the scope of the producer that is busy when the producer fails gets the cancellation; on the JVM it gets the exception itself. The raw channel (`asGo()`) sees a close without a cause.
- Goldens: `produce_failure`, `channel_close_cause` (both `.race`). Tests: `rt/closecause_test.go`. Benchmarks: `rt/channel_bench_test.go`.
- Findings (not part of this ticket, in the report): a `send` or `receive` that need not wait throws at random in a cancelled coroutine; `close()` takes the element of a waiting sender; the text and the exception of a closed `ChannelResult`.
- Verification: `goldenTest` 1243 passed, 0 failed, 0 skipped; `goldenProdTest` 1228 passed, 0 failed, 15 skipped (export and library cases); `go vet` and `go test -race ./...` in `rt`, `rt` also with Go 1.26.0; `checkStdlib`. The two goldens as binaries: 400 and 450 runs with `-race`, 1400 and 1500 without, on 1 to 8 threads, no other output (100, 150, 400 and 500 of them with the final `rt`).
- Cost: the machine code of `hasNext` for an open channel is the old one; `send` stores three more words. Channel benchmarks old against new: within the noise of a loaded machine (medians 0.97 to 1.04). Not run: `e2eTest`, `launcherCheck`, unit tests of the compiler (the compiler did not change).
