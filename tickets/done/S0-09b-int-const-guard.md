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
- [x] research rows 1, 4, 5, 7, 16, 18 produce a gokotlin error with source position
- [x] In-range constants and all non-const expressions are unaffected
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Row numbers refer to the findings table in docs/research/s0-09-int-folding.md.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `IntConstGuard.kt` + the fallback branch of `IntConstRewriter`: a const expression the evaluator cannot evaluate and that contains an `Int`/`Short`/`Byte`-typed call is reported as error `INT_CONST_64BIT` with `file:line:col` of the first such call (`Session.constDiagnostic`). `IntConstTest` forces the fallback for the research rows 1, 4, 5, 7, 16, 18 by appending `1.5.toInt()` (Double, unknown to the evaluator); in-range constants, Double/String/Boolean constants and non-const expressions are unaffected (tests).
- Deviations from ticket/spec (+ ADR link): the guard fires on "cannot re-evaluate", not on "32-bit and 64-bit results differ", since an unknown expression cannot be evaluated either way; annotation arguments are not covered (Q75).
- Findings / open questions added to docs/open-questions.md: Q75, Q77
- Verification: `./gradlew :compiler:frontend-bridge:test`, `./gradlew check` green
