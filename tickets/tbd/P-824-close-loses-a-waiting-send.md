# P-824 · `close()` while a sender waits loses its element

| Field | Value |
|---|---|
| Stage / WP | S7, 0.22.2 |
| Depends on | P-787 |
| Route | major |
| Spec | ADR-0029 section 6, docs/dialect.md (channels) |

## Goal
**Silently wrong.** An element whose `send` waits when the channel is closed is still received, as on the JVM.

```kotlin
val ch = Channel<Int>()
launch { try { ch.send(7); println("sent") } catch (e: ClosedSendChannelException) { println("send threw") } }
delay(50); ch.close(); println("received ${ch.receiveCatching().getOrNull()}") // JVM: received 7, sent. Ours: received null, send threw
```

## Scope
- in: `close()`, `close(cause)`, a rendezvous and a full buffered channel, several waiting senders
- in: a Go `close` makes a waiting send panic, and `Channel` is the bare `chan T` (ADR-0029). If it cannot be done without a cost on the open channel, the way out is documentation: write the options down and ask the owner

## Acceptance criteria
- [ ] Same output as the JVM, or an ADR amendment and an entry in `docs/dialect.md`
- [ ] Channel micro benchmark (`rt/channel_bench_test.go`) within ±0.05
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-787 (2026-12-29); old, also in 0.22.0-alpha.

## Completion note
