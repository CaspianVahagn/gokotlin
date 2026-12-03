# P-13 · Smart casts, type tests and codegen polish

| Field | Value |
|---|---|
| Stage / WP | S3 / S0 (plan) |
| Depends on | R-01 |
| Route | scout |
| Spec | docs/open-questions.md (Q46 Q56 Q58 Q61 Q62 Q70 Q96 Q99 Q101 Q102 Q103 Q118 Q130 Q137 Q138 Q139 Q146) |

## Goal
Smart casts of type parameters, type tests on nullable and tuple types, comparisons on smart-cast `Any`, rename warnings, and readability polish of generated Go.

## Acceptance criteria
- [x] every row Q46 Q56 Q58 Q61 Q62 Q70 Q96 Q99 Q101 Q102 Q103 Q118 Q130 Q137 Q138 Q139 Q146 and Q195 dispositioned (resolved, resolved in part, or documented with the reason); golden cases `smart_casts_p13`, `discarded_value`
- [x] the redundant trailing `return` of a try closure and of a catch case removed (Definition of Done item 3)
- [x] `docs/dialect.md`; Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-03
- Summary: **Resolved:** Q46 (`foldSwitchSubject`: `switch f(n) {`), Q56 (rename warning, `GoNaming.renames`), Q102 (comparison on a smart-cast `Any`, `IrToGo.operator`, uses the narrowed temporary inside a comma-ok `if`), Q103 (`rt.AnyOrNil`), Q137 (discarded smart cast), Q138 (`stdlib/src/kotlin/contracts/Contracts.kt` and `contract { returns() implies ... }` in `Preconditions.kt`), Q146 (`IntrinsicLowering` counted the companion receiver as a template argument), Q195 (`IrToGo.discarded`: pure value dropped, else `_ = expr`). **In part:** Q96 (`is T?`, `as T?`, `is Int` of an `Int`; erased generics and enums left), Q139 (`as Pair<Int, Int>`; `Pair<*, *>` needs P-17). **Documented, kept:** Q58 Q61 Q62 Q70 Q99 Q101 Q118 Q130 (reasons in the rows). Also: the bare `return` that ended a try closure or a catch case is dropped (`dropTrailingReturn`). rt: `IsOrNil`, `AsOrNilCast`, `AsPtrOrNilCast`, `AnyOrNil` with tests.
- Deviations from ticket/spec (+ ADR link): none; Q96 / Q139 only in part, for want of the generics representation (P-17). No ADR.
- Findings / open questions added to docs/open-questions.md: Q211
- Verification: `./gradlew check :cli:test e2eTest` green (199 golden cases); `(cd rt && gofmt -l . && go vet ./... && go test ./...)` green. Changed existing goldens: `finally_jump`, `inline_discard`, `result`, `stacktrace`, `try_catch`, `try_catch_more`, `try_stdlib`, `use`, `use_go_closer` (`.go` only: dead trailing `return` lines gone); `when_basic`, `string_index_char` (`.go` only: `switch f() {` instead of a temporary).
