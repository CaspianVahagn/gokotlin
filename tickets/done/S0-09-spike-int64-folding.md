# S0-09 · Spike: `Int` = 64-bit vs frontend constant folding

| Field | Value |
|---|---|
| Stage / WP | plan §5 risk "D1" |
| Depends on | S0-05 |
| Route | research |
| Spec | gokotlin-implementation-plan.md §2 D1, §5; docs/open-questions.md Q5 |

## Goal
Know exactly where the K2 frontend/IR assumes 32-bit `Int`, and decide keep-D1 or fallback ADR.

## Scope
- in: constant folding (`Int.MAX_VALUE + 1`, `1 shl 40`, literal `3_000_000_000` typed as Int/Long), `const val` evaluation, `ConstEvaluationLowering`, overflow diagnostics, `Int.MAX_VALUE` itself, `toInt()` truncation from `Long`, `Char.code`
- out: implementing fixes (create follow-up ticket(s) instead)

## Deliverables
- `tests/golden/int64_semantics.kt` + `.out` documenting intended D1 results (marked expected-fail via `.err` or a `.skip` file if runner support is needed — add minimal `.skip` support if so)
- `docs/research/s0-09-int-folding.md` (new): findings table (expression · frontend result · Go result · intended)
- ADR `docs/adr/000N-int-width.md` only if fallback (`int32`) is recommended

## Acceptance criteria
- [ ] every expression in scope has a row with observed behaviour
- [ ] recommendation: keep D1 with list of required mitigations (e.g. disable folding for Int, custom `MAX_VALUE`) **or** fallback ADR
- [ ] follow-up tickets created in `tickets/tbd/` and listed in `tickets/README.md` if mitigations are needed
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append below, then `git mv` this file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: measured 23 rows with the real bridge (irDump) and `go run`; findings in docs/research/s0-09-int-folding.md. Only frontend-folded constants (`const val`, annotation args, templates of consts) use 32-bit wrap; non-const expressions, default values, `when` conditions, shifts and `toInt()` stay IR calls. `tests/golden/int64_semantics.{kt,out,skip}` encode the intended D1 results (SKIP).
- Recommendation: keep D1 (no ADR); mitigations S0-09a (bridge 64-bit re-evaluation, FIR keeps the original initializer), S0-09b (guard diagnostic), S0-09c (never run ConstEvaluationLowering), S0-09d (stdlib MAX_VALUE/code intrinsics).
- Deviations from ticket/spec (+ ADR link): none; `.skip` support already existed in the runner. `Int.MAX_VALUE` and `Char.code` could not be probed (missing in stub stdlib). `ConstEvaluationLowering` behaviour was read from source, not run (not wired in our pipeline); its interpreter width is assumed 32-bit.
- Findings / open questions added to docs/open-questions.md: Q5, Q21 updated; Q32, Q33 added
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=int64_semantics` -> SKIP with reason
