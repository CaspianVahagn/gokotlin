# P-184 · Reified casts of a primitive, `String` or `null` operand after inlining (Q517)

| Field | Value |
|---|---|
| Stage / WP | follow-up, 2026-12-10 |
| Depends on | P-157, P-177 |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | Q517 (found in P-177) |

## Goal
`safe<Int>("x")`, `topLevel<String>("s")` and `nullableCast<PingA>(null)` of an inline reified cast compile and behave as on the JVM.

## Scope
- in: `operatorTarget` (P-157) accepts a primitive / `String` / `Nothing?` operand after inlining: box to `any` and assert, identity for the same type, `nil` for `null`

## Acceptance criteria
- [ ] golden covering the three examples, top-level and member forms
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
