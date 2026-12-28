# P-804 · Constants of Kotlin 2.5 (`const val` with `trim`, `uppercase`, unsigned numbers)

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | major |
| Spec | D1, D3, S0-09c, ADR-0061 |

## Goal
The constant evaluation of Kotlin 2.5 is switched on without wrong values.

## Scope
- in: `IntrinsicConstEvaluation` is off since the migration, because `const val M = 4294967295u + 1u` became 0; here it is 4294967296
- in: go through the table of the evaluator (`canEvalOp`) against our 64-bit `Int` and `UInt`, byte lengths (`"é".length`) and case conversion (`"ß".uppercase()`, P-798); compute ourselves or refuse what differs
- out: a change of D1 or D3

## Deliverables
- `compiler/frontend-bridge`, goldens, `docs/dialect.md`

## Acceptance criteria
- [ ] Every function of the table has a case: right value or a diagnostic
- [ ] `const val` and `val` with the same initializer give the same value
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the Kotlin 2.5 spike of P-514 (2026-12-28).

## Completion note
