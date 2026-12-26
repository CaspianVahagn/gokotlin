# P-651 · `ch?.trySend(v)` on a nullable channel

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib), 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
A safe call of a channel function on a `Chan<T>?` compiles.

## Evidence
2026-12-26, found while doing P-647: `fun f(c: Chan<Int>?) { c?.trySend(1) }` gives `unsupported: implicit cast from kotlin.Chan? to kotlin.SendChan (... S3-08)`; the same for `?.tryReceive()` and `RecvChan`. A diagnostic, not wrong Go.

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
