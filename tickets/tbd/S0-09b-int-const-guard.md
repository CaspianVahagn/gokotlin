# S0-09b · Guard: error on Int constants that overflow 32 bits

| Field | Value |
|---|---|
| Stage / WP | plan §5 risk "D1" (follow-up of S0-09) |
| Depends on | S0-05, S0-09 |
| Route | drone |
| Spec | docs/research/s0-09-int-folding.md; gokotlin-implementation-plan.md §2 D1 |

## Goal
No silent 32-bit constant miscompile while S0-09a is not done.

## Scope
- in: bridge/FIR check giving an error when a `const val` Int expression (or Int annotation argument) evaluates differently in 32-bit and 64-bit (overflow, `shl` count >= 32, `Long.toInt()` out of Int32 range)
- out: re-evaluation (S0-09a)

## Deliverables
- check in `compiler/frontend-bridge` + diagnostics tests

## Acceptance criteria
- [ ] research rows 1, 4, 5, 7, 16, 18 produce a gokotlin error with source position
- [ ] In-range constants and all non-const expressions are unaffected
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Row numbers refer to the findings table in docs/research/s0-09-int-folding.md.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
