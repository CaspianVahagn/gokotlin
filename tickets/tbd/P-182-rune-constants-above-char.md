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
- [ ] StubGeneratorTest: `KeyUp`-style constant above `unicode.MaxRune` is emitted
- [ ] golden or e2e: `KeyPressMsg(code = KeyUp)` compiles to `tea.KeyPressMsg{Code: tea.KeyUp}` (or a stub-based equivalent)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-046. Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
