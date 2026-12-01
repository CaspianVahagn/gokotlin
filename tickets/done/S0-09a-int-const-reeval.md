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
- [x] `tests/golden/int64_semantics` passes (remove its `.skip`; the `Int.MAX_VALUE` / `.code` lines need S0-09d)
- [x] Constant expressions the mini evaluator does not know fall back to the S0-09b diagnostic
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Row numbers refer to the findings table in docs/research/s0-09-int-folding.md.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `compiler/frontend-bridge/.../IntConstEvaluator.kt` (`IntConstRewriter`): after FIR resolve and before fir2ir, every `const val` is re-evaluated from its original FIR `initializer` with a 64-bit mini evaluator (literals, unary/binary arithmetic, `shl shr ushr and or xor inv`, `toInt/toLong/toByte/toShort`, `Char.code`, references to other consts, string templates, comparisons, `&& || !`) and `evaluatedInitializer` is replaced; fir2ir builds the field constant from it and `ConstInliner` inlines it into every use. A value beyond 32 bits becomes an `IrConst` of kind Long with type Int, printed as a plain Go number (`IrToGo.const`). Wired in `Session.kt`. Unit tests `IntConstTest`; `tests/golden/int64_semantics` un-skipped (`.skip` deleted) and passing; new golden `int_consts`. `IrToGo.wrappedConstInt` folds `Int`/`Long` constant arithmetic that leaves the 64-bit range (`Int.MAX_VALUE + 1`), because Go constant expressions do not wrap (Q37).
- Deviations from ticket/spec (+ ADR link): annotation arguments (row 21, best effort) not re-evaluated, Q75; the golden case `int64_semantics` lost its annotation lines (the backend rejects annotation classes); `const val F = 'a'.code` is not a Kotlin const expression with the stub stdlib (FIR rejects it), so row 17 only applies to non-const code.
- Findings / open questions added to docs/open-questions.md: Q75, Q76, Q77 (Q5, Q21, Q32, Q33, Q37 updated)
- Verification: `./gradlew build`, `goldenTest -Pcase=int64_semantics` PASS, `./gradlew check` green
