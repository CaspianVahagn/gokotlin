# P-471 · Value classes and nullable results inline in Go

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (value classes, nullable values) |

## Goal
Two shapes that keep a small function out of Go's inliner, or make its result escape, cost no allocation.

## Evidence (0.18.0-alpha)
`TopicName.of(s)` returns `rt.Ptr(newTopicName(s))`; `newTopicName` is `t := TopicName(value); return t`, and Go says `cannot inline TopicNameOf: cost 81 exceeds budget 80`: one allocation per MQTT PUBLISH. `ReasonCode.of` returns `rt.Ptr(it)` inside a loop, which always escapes: 29 ns and 1 allocation, 18 ns and 0 with the return behind the loop. [smell analysis](../../docs/research/2026-12-generated-go-smells/README.md) A4, A5, details in `mqtt.md`.

## Scope
- in: a value class constructor that only stores its value is `return T(value)`
- in: `return <boxed scalar>` inside a loop: the value is kept, the box is made behind the loop, if that is readable
- out: `T(value)` at every call site, the `*T` representation of nullable values (Q601)

## Acceptance criteria
- [x] golden: a value class with and without `init`, a secondary constructor; `firstOrNull` on an enum's entries, a return in a nested loop, with `finally`
- [x] `go build -gcflags=-m` shows `TopicNameOf` of gokt-mqqt as inlinable (evidence in the completion note)
- [x] an allocation count for both shapes, before and after
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
`ClassCodegen.kt` (`valueConstructor`). If the second part makes the Go harder to read or touches many goldens, stop, leave it out and say so.

## Completion note

2026-12-24.

- A value class constructor that only stores its value is `return T(value)` (`valueConstructor`; golden `value_class_constructor`). With `init` blocks the variable stays.
- gokt-mqqt (copy in `/tmp`, `go build -gcflags=-m=2`): before `cannot inline TopicNameOf: function too complex: cost 81 exceeds budget 80`; after `can inline TopicNameOf with cost 76`, inlined at `Broker.kt:405`. Benchmark of `TopicNameOf` with a result that is not kept: 40 ns, 16 B, 1 allocation -> 12 ns, 0 B, 0 allocations.
- **Second part left out** (the ticket allows it): `return rt.Ptr(x)` in a loop. Measured on the two shapes of an enum lookup over 43 entries (the second written by hand): 38 ns, 8 B, 1 allocation -> 8 ns, 0, 0. The Go would need a value variable, a found flag and a `break` for the `return`, more with `finally`, nested loops and labels, at every `return x` of a boxed scalar in a loop (26 places in the goldens and `gokt/`). Q1152.
- Deviation: the golden has no secondary constructor: value classes do not support one (`unsupported: secondary constructor of value class`, golden `value_class_unsupported_shapes`). `firstOrNull` on enum entries, nested loops and `finally` are in the golden, their Go is unchanged.
- Verification: as P-470.
