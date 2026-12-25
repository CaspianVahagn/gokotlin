# P-541 · `select` as an expression, `trySend` / `tryReceive`, `1.2.seconds`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (channels); ADR-0029 |

## Goal
The usual channel idioms read as in Kotlin.

## Evidence (0.19.0-alpha, gokt-physics; programs and Go output: `~/development/gokotlin/gokt-physics/docs/gokotlin-findings.md`)
- **PH-009:** `select { onSend(ch, v) { return true }; default { return false } }` as the last statement: `Missing return statement`; `select` has no value. Four of the six selects of the simulation are a non-blocking send or receive
- **PH-008:** `1.2.seconds`: `Unresolved reference 'seconds' on receiver of type 'Double'`

## Scope
- in: `ch.trySend(v): Boolean`, `ch.tryReceive(): T?` (a closed channel: look at `receiveOrNull`), as a Go `select` with `default`
- in: `select` whose cases all have a value of one type is an expression; a `select` that cannot complete needs no `return` behind it
- in: `Double` durations of `gokotlin.concurrent`, rounded as `kotlin.time` does

## Acceptance criteria
- [ ] Goldens for every case of the evidence, output equal to JVM Kotlin where it exists
- [ ] The workaround in gokt-physics (marked `// PH-nnn`) can go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
