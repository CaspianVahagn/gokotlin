# P-291 · Readable Go polish found by the DSL probes: `string(b)`, discarded results (spec 08 X8)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | — |
| Route | major |
| Spec | docs/spec/08-stdlib-dsls.md#07-cross-cutting-prerequisites |

## Goal
Generated Go reads like the hand-written targets of spec 08.

## Scope
- in: `string(b)` for a Go `[]byte` known to be UTF-8 output instead of the current conversion; a discarded `fResult` as `_ = f()`, and in a `finally` as `defer f()`; Q666 (inline-folded constant in a temporary) if cheap
- out: —

## Acceptance criteria
- [ ] goldens show the forms, no `.out` changes
- [ ] Definition of Done 3
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Probes P1, P5. Any time; readability only.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
