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
- [x] `fun outer() { fun sq(x: Int) = x * x }` → `sq := func(x int) int { return x * x }`
- [x] Recursive local fun emits the `var f func...; f = ...` form and compiles
- [x] `var c = 0; val inc = { c++ }; inc(); inc()` prints `2` (capture by reference, no boxing)
- [x] `val f: (Int) -> Int = { it + 1 }` → `f := func(it int) int { return it + 1 }`
- [x] `() -> Unit` lambda emits `func() {...}` with no `return struct{}{}`
- [x] No `SharedVariables`/`Ref` boxing in output
- [x] `./gradlew goldenTest` green incl. new cases
- [x] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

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
- Date: 2026-12-01
- Summary: No IR lowering was needed for the basic shape: fir2ir already leaves lambdas/local funs in place. `codegen/FuncTypes.kt` maps `FunctionN`/`KFunctionN` to Go `func` types (via `TypeMapper.map`); `Builtins` classifies `invoke` and local-function calls; `IrToGo` prints `IrFunctionExpression` / local `IrSimpleFunction` as func literals (`name := func...`, recursive: `var name func...; name = ...`, unused: `_ = name`), `::f` of user/local functions as the function value, adapted references as a func literal. `ExpressionToStatementLowering` lowers each literal as a function of its own (own `_t<n>` counter) and fixes Q41 with `ClosureWrites` (closure-assigned vars are spilled before later calls, also for plain call arguments because gc reads variables after calls). Goldens: local_fun, lambdas, lambdas_refs, trailing_lambda, closure_capture; tests in ExpressionLoweringTest and LineCoverageTest (walks into literals).
- Deviations from ticket/spec (+ ADR link): The deliverable files `LocalFunctionLowering/LambdaLowering/CallableReferenceLowering/FuncTypeMapping` were not created: no IR reshaping is needed, the work is `codegen/FuncTypes.kt` plus IrToGo dispatch. `trailing_lambda` and `closure_capture` also have `.go` (committed like the other cases).
- Findings / open questions added to docs/open-questions.md: Q47, Q48; Q41 row updated
- Verification: `mise exec -- ./gradlew build` and `mise exec -- ./gradlew check` green (22 golden PASS, int64_semantics SKIP; driver unit tests incl. new closure cases).
