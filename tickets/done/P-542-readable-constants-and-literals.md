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
- [x] Goldens for every case of the evidence, output equal to JVM Kotlin where it exists
- [x] The workaround in gokt-physics (marked `// PH-nnn`) can go
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary:
  - PH-002: a read of a `Double` or `Float` constant uses its name. An operation on constants keeps the names only where Go computes Kotlin's bits: a `Float` constant and a `Double` constant without an exact binary value are typed in Go (`const TENTH float64 = 0.1`), as Go rounds typed constants after each operation. NaN, the infinities and -0.0 stay variables.
  - PH-018: a literal is written as in the source (`0xD8A25E`, `1_000_000`), read off the token by `frontend-bridge/LiteralSpellings.kt` when it has the value of the IR constant.
  - PH-003: `repeat(STEPS)` is `for it := 0; it < STEPS; it++`.
  - PH-024: constants and parameters behind a call initialiser stand in the struct literal, zeros are left out; not for an `object`, nor once `this` was handed out.
  - PH-027: `30.m` of a small public extension of `Number` is `NewMeters(30.0)` (`lower/NumberReceiverLowering.kt`); a larger one keeps the box (documented).
- Deviations: a `Double` constant without an exact binary value now has a type for Go consumers. A debugger does not step into an inlined `Number` getter.
- Findings: Q1280 (Kotlin/JVM leaves out an initialiser that is the default value; not changed).
- The workarounds in gokt-physics marked PH-002, 003, 018, 024, 027 can go (that repository was not changed).
- Goldens: new `readable_constants`. The four tickets of this batch (P-543, P-546, P-542, P-547) change the Go of 405 existing golden files, read in full; no existing `.out` changed. `inline_pair_escape.escape` has another column (same line, same allocation).
- Verification (all four tickets together, 2026-12-25): the 413 affected golden cases pass, 411 of them also with `--prod` (2 export cases are skipped there); the probes for JVM Kotlin are equal, dev and `--prod`; `:compiler:goast:test`, `:compiler:backend:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, `launcherSync`, `launcherCheck` green; `:compiler:driver:test`: 3 of 326 failed on expectations that treated `fun x() = 1` as a call with an effect; corrected, their two classes are green. The full `goldenTest` and `e2eTest` are the sentinel's.
