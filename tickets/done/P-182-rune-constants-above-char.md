# P-182 · Bind rune constants above the Unicode range (GK-046)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-046"; `compiler/driver/.../stubgen/`, `bind/` |

## Goal
Go rune constants such as `tea.KeyUp` (1114113) are bound, since a gokotlin `Char` is a Go `rune` (int32).

## Scope
- in: the binder/stub generator emits rune constants up to 2^31-1 as `Char` (or documents why `Int`); the omitted note carries the value otherwise

## Acceptance criteria
- [x] StubGeneratorTest: `KeyUp`-style constant above `unicode.MaxRune` is emitted
- [x] golden or e2e: `KeyPressMsg(code = KeyUp)` compiles to `tea.KeyPressMsg{Code: tea.KeyUp}` (or a stub-based equivalent)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-046. Read the finding in full for the repro, the actual output and the suggested fix.

## Completion note
- Date: 2026-12-10
- Summary: a Go `rune` constant that a Kotlin `Char` literal cannot write (above `'\uffff'`, a surrogate, negative) is now bound as `public external val KeyUp: Char // rune 1114113, beyond a Char literal: the Go constant is read` with its `@GoName`, so a read is the Go constant `tea.KeyUp` (a gokotlin `Char` is the Go `rune`, int32). A `const val` with `1114113.toChar()` was rejected: the frontend folds `toChar()` to a 16-bit JVM char, which would silently give `'\u0001'`. `PackageStub.constant` / `charLiteral` (`compiler/driver/.../stubgen/PackageStub.kt`); a value outside int32 (go/types never gives one for a rune) stays omitted with the value (`constant 2147483648 is not a rune`). No change in `bind/` (the JSON already has the value).
- Tests: `StubGeneratorTest` "a rune constant beyond a Char literal is an external property ..." (1114113, 2147483647, -1, a surrogate, `'\uffff'` still a literal, untyped rune still `Int`, out-of-range omitted); `StubFrontendTest` synthetic package reads `KeyUp` and uses it as a `when` branch, zero frontend errors; e2e `bubbletea_showcase`: `KeyPressMsg().apply { code = KeyUp }` (Go `_t1 := &tea.KeyPressMsg{}; _t1.Code = code`, the stub-based equivalent of `tea.KeyPressMsg{Code: tea.KeyUp}`: a Go struct has the zero constructor only), `when (k.code) { KeyUp -> ...; KeyDown -> ...; '\r' -> ... }` (Go `if _t1 == tea.KeyUp { ... } else if _t1 == tea.KeyDown ...`), `KeyUp.code == 1114113`, `keystroke() == "up"`, and the arrows move the board cursor.
- Deviations from ticket/spec (+ ADR link): `KeyPressMsg(code = KeyUp)` is written `KeyPressMsg().apply { code = KeyUp }` (the ticket allows a stub-based equivalent). No ADR: same shape as the external `val` of a named-type constant (ADR-0009, P-106).
- Findings / open questions added to docs/open-questions.md: none
- Docs: `docs/dialect.md` (typed Go constants bullet, binding table row `const`); `tests/e2e/bubbletea_showcase/README.md`. Docs site: listed in the major report (not applied here).
- Verification: `./gradlew :compiler:driver:test --tests 'gokotlin.driver.stubgen.*'` green; `./gradlew e2eTest -Pcase=bubbletea_showcase` PASS, generated Go `gofmt -l` empty, `go vet` clean; `./gradlew build` green (402 goldens + 9 debug cases, launcherCheck OK; `gokt/` unchanged: the launcher binds no rune constant beyond a Char literal); the full `./gradlew e2eTest` ran with P-173 on top (its completion note).
