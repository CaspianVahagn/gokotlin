# S4-11 · Discarded inline results and `return` after never-completing blocks (Q143, Q144)

| Field | Value |
|---|---|
| Stage / WP | S4 follow-up (plan) |
| Depends on | S4-04 |
| Route | drone |
| Spec | docs/spec/03-core-language.md; docs/adr/0008-try-catch-closure.md |

## Goal
Two shapes found in S4-04 generate Go that `go vet` / the Go compiler reject; both must compile.

## Scope
- in (Q143): a non-Unit result of an inlined function used as a statement (`Res("b").use { r -> ...; 0 }`) gets an unread temporary (`var _t2 int; _t2 = 0`): `declared and not used`. No temporary for a discarded value.
- in (Q144): a `return` after a block that never completes (`try { Res("b").use { r -> throw e } }`, or `return` inside a `use` block typed `Nothing`; `return 6` after `use { return 5 }`): `unreachable code` / `missing return`. Repro in the S4-04 completion note (tickets/done/S4-04-use-closeable.md).
- out: other vet findings (new ticket each).

## Deliverables
- the lowering fix (`lower/ExpressionToStatementLowering.kt`, `lower/ReturnableBlocks.kt` or the try lowering in `IrToGo.kt`)
- `tests/golden/inline_discard.kt` + `.out` + `.go` (new) with each shape

## Acceptance criteria
- [ ] each shape of Q143 and Q144 compiles, `go vet` clean, runs with Kotlin's output
- [ ] `./gradlew check :stdlib:checkStdlib` green
- [ ] Definition of Done (CLAUDE.md) satisfied; Q143, Q144 resolved

## Notes
S2-09 added `terminates` / `neverCompletes` in ExpressionToStatementLowering (statements after a `Nothing` statement are dropped): extend rather than duplicate.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
