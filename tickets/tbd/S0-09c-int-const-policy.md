# S0-09c · Policy: no IR const evaluation; Long-kind IrConst emission

| Field | Value |
|---|---|
| Stage / WP | plan §5 risk "D1" (follow-up of S0-09) |
| Depends on | S0-09 |
| Route | drone |
| Spec | docs/research/s0-09-int-folding.md; gokotlin-implementation-plan.md §2 D1 |

## Goal
Nothing in our pipeline re-folds Int with 32-bit semantics.

## Scope
- in: never run `ConstEvaluationLowering`/`runConstOptimizations`; no `@IntrinsicConstEvaluation` in the stub stdlib (tripwire in `:stdlib:checkStdlib`); note in backend docs; backend emits Long-kind `IrConst` as a typed `int64` (row 9, Q30)
- out: re-evaluation (S0-09a)

## Deliverables
- tripwire check, note in backend docs

## Acceptance criteria
- [ ] `checkStdlib` fails when `IntrinsicConstEvaluation` appears in `stdlib/`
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
