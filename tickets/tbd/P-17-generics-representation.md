# P-17 · Generics representation gaps (from P-09)

| Field | Value |
|---|---|
| Stage / WP | S3 (plan), post-POC; split from P-09 on 2026-12-02 |
| Depends on | R-01, P-09 |
| Route | research → scout |
| Spec | docs/open-questions.md Q47 Q88 Q112 Q113 Q115 Q124 Q128; docs/adr/0004 (collections) |

## Goal
Decide (ADR) and implement how variance, nullable type arguments, star projections and `Iterable` values map to Go.

## Scope
- in: Q47 function-type variance / nullable function types / adapted callable references; Q88 `List<Circle>` as `List<Shape>`; Q112 `T?` with a non-nullable type argument; Q113 `Box<*>` member access and `is`; Q115 Go names of generic extensions; Q124 a class as an `Iterable<T>` value; Q128 arity-first constructor mangling
- out: Go generics in interop (P-19)

## Acceptance criteria
- [ ] ADR with the chosen representations (research first; list the rejected options)
- [ ] golden case per Q, or a diagnostic case where the ADR keeps a limit
- [ ] the Q rows dispositioned; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
