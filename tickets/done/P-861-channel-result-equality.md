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
- [x] golden `channel_result_equality`; the output is that of kotlinx.coroutines on the JVM, normal and `--prod`
- [x] `rt/bench`: no added cost for receive and send; `ChannelResult` keeps its size
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-825 (2026-12-30), older than that work.

## Completion note
- Date: 2026-12-30
- `rt.ChannelResult` has `Equals` and `HashCode`, declared in the stdlib like those of `Result`: equal values (as the component of a `Pair` compares: NaN equals NaN, `0.0` is not `-0.0`, a null list is not the empty one), two failures, or two closed results with equal causes. The hash of a failure is a constant, on the JVM the identity hash of one object.
- A `ChannelResult` is a key by `hashCode` / `equals` (`TypeMapper.isHashKey`), so sets, maps, `distinct`, `groupBy` and data class keys with one work. They were refused.
- `MemberEffects` counts the `equals`, `hashCode` and `toString` of the held value or cause. Without it `"$log ${if (a == b) { .. } else 0}"` read `log` after an `equals` that writes to it; for `toString` that was wrong since P-825, which is not released.
- Compared with kotlinx.coroutines 1.11.0 on the JVM, normal and `--prod`: 118 lines (39 pairs of values, every pair of 8 states, nullable, `Any?`, generic `T`, data classes), 22 of keys, 20 of positions, 7 of mixed or generic type arguments, 36 of evaluation order. One line differs: `mutableSetOf(x)` calls `hashCode()` of its element once more than the JVM, as for any class (old).
- Breaking: a generic function of the program that uses its `T` as a key is refused for a `ChannelResult`, as for a `Result`. It compiled and found no equal ones.
- Still refused: `ChannelResult<*>` has no Go type (old).
- Cost: `ChannelResult` keeps its 16 bytes (`TestChannelResultSize`). The machine code of `Send`, `TrySend`, `Receive`, `ReceiveCatching`, `TryReceive` and of the channel benchmarks is the same (1705 instructions, addresses left out), so no benchmark was run.
- Golden: `channel_result_equality`. No existing golden changed.
- Verification (2026-12-30): 385 related goldens (runner started with the cases that use channels, results, hashed keys, own `equals` / `toString`, P-692, P-693, P-715, P-825) 385 passed, with `--prod` 383 passed and 2 skipped (export cases); `:compiler:backend:test` 60 passed; `go vet ./...` and `go test ./...` in `rt` green. The full `goldenTest` and `:compiler:driver:test` are left to the coordinator after the merge, the docs site too.
