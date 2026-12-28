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

`rt.Produce` (`rt/channel.go`) closes the channel only when the producer ended without a failure; by the code, that consumer waits for ever. Not run with gokotlin yet: the first step is a program that shows it.

## Scope
- in: the cause of a closed channel (`receive`, `for`, `receiveCatching`, `consumeEach`), for `produce` and `close(cause)`; a consumer in the scope of the producer still sees the cancellation first, or the same exception
- out: the raw `Chan`

## Acceptance criteria
- [ ] The program prints what JVM Kotlin prints, normal and `--prod`, also with `-race` and many runs; golden
- [ ] nats-gokt and gokt-mqqt: benchmarks within ±0.05
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Until then: consume the channel of a `produce` in the scope that started it (`docs/dialect.md`, `produce`).
