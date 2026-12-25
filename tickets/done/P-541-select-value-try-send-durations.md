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
- [x] Goldens for every case of the evidence, output equal to JVM Kotlin where it exists
- [x] The workaround in gokt-physics (marked `// PH-nnn`) can go
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-25. `SelectScope<R>` and `select<R>` with a value (`lower/SelectValueLowering.kt`), `trySend` / `tryReceive` (inline, a `select` with `default`; null also for a closed channel), `Double` durations (`rt/duration.go`: half up as `kotlin.time`, NaN throws, saturates, ADR-0059). Golden `chan_select_value`; docs dialect.md, channels and concurrency pages. Deviations: `RecvValChan` overloads are `LowPriorityInOverloadResolution` (new internal annotation) because the generic scope made them ambiguous; `x + select { }` needs `select<Int>`. The gokt-physics workarounds PH-008 and PH-009 compile away (tried on a copy).

Verification: `./gradlew goldenTest` (875 pass, 4 header goldens then updated for `quiet=` and re-run); `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:checkStdlib launcherCheck` pass; `rt` gofmt, go vet, go test pass.

Review fix (2026-12-25): a valued `select` whose cases all return or throw is a `Nothing` statement (was an unused Go variable).
