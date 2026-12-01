# S1-08 · Labeled returns in non-inline lambdas

| Field | Value |
|---|---|
| Stage / WP | S1.9 (plan) |
| Depends on | S1-07 |
| Route | drone |
| Spec | docs/spec/03-core-language.md#functions--lambdas-s1-06--s1-09 |

## Goal
Lower `return@label` inside non-inline lambdas to a plain `return` of the Go func literal.

## Scope
- in: `return@lbl value`, `return@lbl` (Unit), implicit label (`return@map`), anonymous `fun` expressions with plain `return`
- in: nested lambdas, each label resolving to its own func literal
- out: `return@forEach` etc. in **inline** lambdas → S2-01 (becomes `continue`/assignment+`goto`/`break`); non-local `return` from inline lambdas → S2-01
- out: return from `try`/`finally` → S4-02

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/LabeledReturnLowering.kt` (new) – resolve `IrReturn.returnTargetSymbol` to enclosing func literal
- `tests/golden/labeled_return.kt` + `.out` + `.go` (new)
- `tests/golden/labeled_return_nested.kt` + `.out` (new)

## Acceptance criteria
- [x] `val f = lbl@{ x: Int -> if (x < 0) return@lbl 0; x * 2 }` → `return 0` inside the literal
- [x] `return@lbl` in a `() -> Unit` lambda → bare `return`
- [x] Outer function's own `return` unaffected when nested lambda returns
- [x] Inline-lambda labeled returns marked pending in golden comment, referencing S2-01 (not silently wrong)
- [x] `./gradlew goldenTest` green incl. new cases
- [x] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: `ReturnableBlockTransformer` (backend.common)
- pitfall: last-expression lambda value must still be returned (`return <expr>`), but not for Unit-typed lambdas
- pitfall: Go "missing return" when a `Nothing` call ends the function; end with `panic` (D10)
- dialect.md: none

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `IrReturn.returnTargetSymbol` already points at the lambda, so `IrToGo.ret` emits a plain Go `return` (with the value, or bare for Unit) when the target is the function literal being generated and reports a diagnostic (S2-01) when the target is an enclosing function (non-local return from an inline lambda). Goldens labeled_return and labeled_return_nested (nested labels, outer return unaffected, anonymous `fun`, Unit `return@label`).
- Deviations from ticket/spec (+ ADR link): No `LabeledReturnLowering.kt`: nothing to resolve in IR. The pending inline-lambda case is a comment in labeled_return.kt plus a unit test asserting the S2-01 diagnostic (golden cases must compile and run).
- Findings / open questions added to docs/open-questions.md: Q49
- Verification: `mise exec -- ./gradlew build` and `mise exec -- ./gradlew check` green (22 golden PASS, int64_semantics SKIP; driver unit tests incl. new closure cases).
