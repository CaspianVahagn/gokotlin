# P-542 · Readable Go: names of `Double` constants, hexadecimal literals, zero fields, `repeat(CONST)`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
Constants look in Go as they do in Kotlin.

## Evidence (0.19.0-alpha, gokt-physics; programs and Go output: `~/development/gokotlin/gokt-physics/docs/gokotlin-findings.md`)
- **PH-002:** `const val LIMIT = 3.0; if (v > LIMIT) LIMIT` is `if v > 3.0 { return 3.0 }`, and `const LIMIT` is emitted and unused; an `Int` constant keeps its name. `SLEEP_SPEED * SLEEP_SPEED` is `0.0025000000000000005`
- **PH-018:** `color = 0xD8A25E` is `14197342`; in a `const val` it stays hexadecimal
- **PH-003:** `repeat(STEPS)` is `_t1 := STEPS; for it := 0; it < _t1; it++`
- **PH-024:** `P{Id: 0}` and then a statement for each constant field behind the first initialiser that is a call
- **PH-027:** `val Number.m get() = Meters(toDouble())`, `30.m`: the constant is boxed into an `any`, a type switch at run time finds it

## Scope
- in: the first four; careful with Float and Double: the value must stay the one Kotlin computes (P-495: rounding at each step), so a name only where Go gives the same bits
- in: PH-027 where the receiver has a static primitive type and the getter or function is small; else a documented cost

## Acceptance criteria
- [ ] Goldens for every case of the evidence, output equal to JVM Kotlin where it exists
- [ ] The workaround in gokt-physics (marked `// PH-nnn`) can go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
