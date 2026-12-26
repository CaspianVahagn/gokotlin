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
- [x] Golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: An implicit cast of a `chan T` to the same channel with one direction (the smart cast of `Chan<T>?` to a `SendChan` / `RecvChan` receiver inside a safe call) emits the operand. Goldens `chan_nullable`, `chan_nullable_coroutines`.
- Deviations from ticket/spec: none
- Findings / open questions added: none
- Verification: both goldens, normal and --prod; the coroutines one against JVM Kotlin.
