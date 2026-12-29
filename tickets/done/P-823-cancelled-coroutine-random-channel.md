# P-823 · A cancelled coroutine: `send` and `receive` that need not wait succeed or fail at random

| Field | Value |
|---|---|
| Stage / WP | S7, 0.22.2 |
| Depends on | P-787 |
| Route | major |
| Spec | ADR-0029 section 6, docs/dialect.md (channels) |

## Goal
**Silently random.** A `send` with room in the buffer and a `receive` of a buffered element complete in a cancelled coroutine, as on the JVM, on every run.

```kotlin
val ch = Channel<Int>(2); ch.send(1)
val job = launch { try { awaitCancellation() } catch (e: CancellationException) { ch.receive(); println("received") } }
delay(1); job.cancelAndJoin()
```

200 rounds of a receive and a send: JVM 200 and 200, ours 103 and 105.

## Scope
- in: `rt.Send`, `rt.Receive`, `ReceiveCatching`, `ChannelIterator.HasNext`: one `select` has both cases ready and Go picks one at random
- in: first observe on the JVM which of them complete, also for a rendezvous channel with a waiting partner and for a closed channel with a cause (P-787, Q273)

## Acceptance criteria
- [x] Golden with many rounds, same output as the JVM, also `--prod` and `-race`
- [x] Channel micro benchmark (`rt/channel_bench_test.go`) within ±0.05
- [x] Definition of Done (CLAUDE.md) satisfied, except the docs site (text in the report)

## Notes
- Found by P-787 (2026-12-29); old, also in 0.22.0-alpha.

## Completion note
- Date: 2026-12-29
- Observed on the JVM first (kotlinx.coroutines 1.11.0, 200 rounds for each of 11 states and 7 operations): an operation that need not wait completes in a cancelled coroutine, one that has to wait throws the `CancellationException`. For a receiver the end of the channel counts as "need not wait" (`ClosedReceiveChannelException`, a closed result, the end of the loop, or the cause). A `send` to a closed channel throws the `CancellationException`.
- Summary: `rt.Send`, `Receive`, `ReceiveCatching` and `ChannelIterator.HasNext` try the channel without waiting, and enter the `select` with `ctx.Done()` only when they have to wait (`rt/channel.go`). The generated code is unchanged.
- The cause of a close (P-787): a cancelled receiver gets it, as on the JVM. Only a consumer that was cancelled with the scope of a failed `produce` still gets the cancellation (Q273, golden `produce_failure`): the entry of the channel keeps what that scope was cancelled with (`rt/closecause.go`). Also corrected by it: a coroutine that calls `close(e)` and then throws `e` gave a waiting receiver the cancellation in 299 of 300 rounds; now the cause, as on the JVM.
- Deviations: ADR-0029 is amended. Limits there: a close and a cancellation at the same moment (16 of 200,000 rounds on 2 threads, 7 on 16, none on 1), and a consumer in an outer scope that fails with the exception of the producer (old, in the report).
- Golden: `cancelled_channel_operations` (`.race`), `.out` from the JVM. Tests: `TestChannelOperationsOfACancelledCoroutine`, `TestCancelledConsumerOfAFailedProducer`; `TestCloseCauseIsCollected` read two numbers without the lock and could fail.
- Benchmarks (old against new, strictly alternating, 10 rounds, load average 23 to 31 on 16 threads, so the noise is large): buffered 0.35, `for` 0.45 to 0.50, results 0.56 to 0.63, `produce` 0.37, starting a `produce` 0.79 to 0.89, rendezvous 0.76 to 0.87, four senders and receivers of one channel 0.88.
- Verification: `goldenTest` 1253 passed, 0 failed, 0 skipped; `goldenProdTest` 1238 passed, 0 failed, 15 skipped (export and library cases); `go vet` and `go test -race ./...` in `rt`, `go test ./...` also with Go 1.26.0; `checkStdlib`. `cancelled_channel_operations`, `produce_failure`, `channel_close_cause` and `channels` as binaries on 1, 2 and 16 threads: 480 runs each without and 120 each with `-race`, no other output. Not run: `e2eTest`, `launcherCheck`, unit tests of the compiler (the compiler did not change).
