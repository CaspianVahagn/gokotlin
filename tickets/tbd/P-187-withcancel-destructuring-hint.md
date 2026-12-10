# P-187 · Unresolved extension in a destructuring declaration: one error with an import hint instead of a cascade (GK-030 remainder)

| Field | Value |
|---|---|
| Stage / WP | genki findings, post 0.5.0-alpha (2026-12-10) |
| Depends on | P-162 |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | genki `docs/gokotlin-findings.md` GK-030 (partly fixed in 0.5.0-alpha), genki release notes L10 |

## Goal
`val (ctx, cancel) = background().withCancel()` without `import gokotlin.concurrent.withCancel` reports one `Unresolved reference 'withCancel'` with the import to add, not two `component1()/component2()` errors first.

## Scope
- in: suppress the COMPONENT_FUNCTION_MISSING follow-up errors whose receiver type is an error type of an unresolved call on the same declaration
- in: the unresolved-name hint (P-162 `LibraryNames`) covers extension functions of `gokotlin.*` libraries (`withCancel`, `withTimeout`, ...)

## Acceptance criteria
- [ ] diagnostic golden with a hand-written `.err`: exactly one error, naming `import gokotlin.concurrent.withCancel`
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
