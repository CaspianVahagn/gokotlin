# P-76 · Reading Go function fields with an `error`, `MutableList` fields that Go sees grow

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; follow-up of P-60, P-64, P-65, P-66, P-68) |
| Depends on | P-65 |
| Route | scout |
| Spec | docs/dialect.md (Calling Go); docs/adr/0009-go-binding-stubs.md (amendment of 2026-12-04) |

## Goal
`val f = client.checkRedirect` and a list that stays shared with a Go slice field (Q383).

## Scope
- in: the `fn:` conversion in the read direction (a Go function value wrapped as a Kotlin lambda), a decision for the `MutableList` field aliasing
- out: slice variables at package level

## Acceptance criteria
- [ ] a golden case that reads and calls a Go function field with an `error` result
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by P-65 (Q383).
