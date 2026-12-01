# S0-09a · Bridge: 64-bit re-evaluation of Int constants

| Field | Value |
|---|---|
| Stage / WP | plan §5 risk "D1" (follow-up of S0-09) |
| Depends on | S0-05, S0-09 |
| Route | scout |
| Spec | docs/research/s0-09-int-folding.md; gokotlin-implementation-plan.md §2 D1 |

## Goal
`const val` Int initializers get 64-bit values instead of the FIR 32-bit fold.

## Scope
- in: after FIR resolve, re-evaluate the original FIR initializers of `const val` (research rows 1, 2, 4, 5, 7, 16, 18) with a 64-bit mini evaluator and overwrite the IR constant; backend accepts a Long payload for Int-typed consts
- in (best effort): Int annotation arguments (row 21)
- out: non-const expressions (already correct)

## Deliverables
- `compiler/frontend-bridge` re-evaluation pass + unit tests; `tests/golden/int64_semantics` un-skipped

## Acceptance criteria
- [ ] `tests/golden/int64_semantics` passes (remove its `.skip`; the `Int.MAX_VALUE` / `.code` lines need S0-09d)
- [ ] Constant expressions the mini evaluator does not know fall back to the S0-09b diagnostic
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
