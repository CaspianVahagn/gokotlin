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
- [ ] Golden with many rounds, same output as the JVM, also `--prod` and `-race`
- [ ] Channel micro benchmark (`rt/channel_bench_test.go`) within ±0.05
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-787 (2026-12-29); old, also in 0.22.0-alpha.

## Completion note
