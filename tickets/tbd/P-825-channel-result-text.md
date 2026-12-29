# P-825 · `ChannelResult`: its text, and what `getOrThrow()` throws

| Field | Value |
|---|---|
| Stage / WP | S7, 0.22.2 |
| Depends on | P-787 |
| Route | scout |
| Spec | ADR-0029 section 6, docs/dialect.md (channels) |

## Goal
- `println(ch.tryReceive())` on a closed channel prints `Closed(null)` as on the JVM (ours `&{0 2}`); also the success, the plain failure and the close with a cause
- `getOrThrow()` on a channel closed without a cause throws `IllegalStateException: Trying to call 'getOrThrow' on a failed channel result: Closed(null)` (ours `ClosedReceiveChannelException`)

## Acceptance criteria
- [ ] Golden, same output as the JVM
- [ ] Channel micro benchmark (`rt/channel_bench_test.go`) within ±0.05
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-787 (2026-12-29); old, also in 0.22.0-alpha.

## Completion note
