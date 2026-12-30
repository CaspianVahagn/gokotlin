# P-861 · `==` of two `ChannelResult`s

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.4 |
| Depends on | P-825 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Two results of a channel are equal when Kotlin says so.

## Scope
- in: **silently wrong**: `ch.tryReceive() == ch.tryReceive()` on a closed channel is false, in Kotlin true; the same for equal values, `contains`, list equality, a set or map key. Pointers are compared
- in: a data class with a `ChannelResult` is refused without a way out ("`ChannelResult.hashCode()` has no Go mapping")
- in: `Closed(cause)`: equal when the causes are equal (for an exception: the same object), as in kotlinx.coroutines
- out: more members of `ChannelResult` (Q272)

## Acceptance criteria
- [ ] golden `channel_result_equality`; the output is that of kotlinx.coroutines on the JVM, normal and `--prod`
- [ ] `rt/bench`: no added cost for receive and send; `ChannelResult` keeps its size
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-825 (2026-12-30), older than that work.
