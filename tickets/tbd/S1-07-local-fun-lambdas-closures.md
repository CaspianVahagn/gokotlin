# S1-07 · Local functions, lambdas, closures, function types

| Field | Value |
|---|---|
| Stage / WP | S1.7, S1.8 (plan) |
| Depends on | S1-02 |
| Route | scout |
| Spec | docs/spec/03-core-language.md#functions--lambdas-s1-06--s1-09 |

## Goal
Emit local functions and lambdas as Go func literals with function types `(A) -> R` → `func(A) R`.

## Scope
- in: local `fun` → `name := func(...) {...}`; recursive → `var name func(...); name = func...`
- in: lambdas (non-inline), trailing-lambda syntax, `it`, closures capturing `val`/`var` by Go reference semantics
- in: function types, higher-order params, function-typed properties/values, callable references `::foo` to top-level funs
- in: `() -> Unit` → `func()`; Unit-returning lambda used as value of generic `R` → `func() struct{}` only where unavoidable (D9)
- out: inline lambdas → S2-01; labeled `return@f` → S1-08; lambdas with receiver → S3-15; bound member references → S3-01/S3-10
- out: SAM conversion of Go func interfaces → S5-07

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/LocalFunctionLowering.kt` (new) – local fun declarations → closure values
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/LambdaLowering.kt` (new) – IrFunctionExpression → `GoFuncLit`
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/CallableReferenceLowering.kt` (new) – top-level function references
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/FuncTypeMapping.kt` (new) – function type → Go `func` type
- `tests/golden/local_fun.kt` + `.out` + `.go` (new)
- `tests/golden/lambdas.kt` + `.out` + `.go` (new)
- `tests/golden/trailing_lambda.kt` + `.out` (new)
- `tests/golden/closure_capture.kt` + `.out` (new) – counter closure, shared mutable capture

## Acceptance criteria
- [ ] `fun outer() { fun sq(x: Int) = x * x }` → `sq := func(x int) int { return x * x }`
- [ ] Recursive local fun emits the `var f func...; f = ...` form and compiles
- [ ] `var c = 0; val inc = { c++ }; inc(); inc()` prints `2` (capture by reference, no boxing)
- [ ] `val f: (Int) -> Int = { it + 1 }` → `f := func(it int) int { return it + 1 }`
- [ ] `() -> Unit` lambda emits `func() {...}` with no `return struct{}{}`
- [ ] No `SharedVariables`/`Ref` boxing in output
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: `LocalDeclarationsLowering` (lifts to top-level with captured params; we want in-place closures, likely use only the capture analysis), `LocalDeclarationPopupLowering`, `AbstractFunctionReferenceLowering`, `SingleAbstractMethodLowering`
- NOT wanted: `SharedVariablesLowering` (Go captures by reference natively)
- pitfall: Go unused variable error for an unused local function; Kotlin warns only: emit `_ = name` or skip emission if unreferenced
- pitfall: Go has no generic methods or generic func literals; generic lambdas must be instantiated at the use site
- pitfall: Go 1.22 per-iteration loop vars matter for captured loop variables
- pitfall: lambda parameter named `it` may shadow; keep Kotlin name
- dialect.md: closure capture semantics, function types

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
