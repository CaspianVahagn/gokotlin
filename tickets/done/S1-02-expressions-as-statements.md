# S1-02 · `if`/`when`/block as expressions → statements + temporaries

| Field | Value |
|---|---|
| Stage / WP | S1.2 (plan) |
| Depends on | S0-06 |
| Route | scout |
| Spec | docs/spec/03-core-language.md#expression--statement-s1-02 |

## Goal
Lower value-producing `if`, `when` and blocks to Go statements assigning `_t<n>` temporaries, with correct evaluation order.

## Scope
- in: `if`-expression, `when`-expression (structure only; branch skeleton from S1-03), `run`-style blocks yielding a value
- in: `Nothing`-typed branches (`return`/`throw`/`TODO()`) end in `panic`/`return` without assignment
- in: hoisting before the current statement while preserving left-to-right evaluation of preceding operands
- in: used as argument, initializer, return value, operand, condition of another `if`
- out: `try`/`catch` as expression → S4-02; elvis `?:` and `?.` → S3-09; short-circuit `&&`/`||` stay Go operators
- out: lambda-body result values → S1-07

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/ExpressionToStatementLowering.kt` (new) – IR pass introducing temporaries
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/Phases.kt` (new/extended) – registers pass last before IR→Go AST (spec 01-pipeline order)
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/TempNames.kt` (new) – `_t<n>` allocator, per-function counter
- `tests/golden/expr_if.kt` + `.out` + `.go` (new)
- `tests/golden/expr_when.kt` + `.out` + `.go` (new)
- `tests/golden/expr_order.kt` + `.out` (new) – side effects in operands before a hoisted `if`

## Acceptance criteria
- [x] `val s = if (x > 0) "pos" else "neg"` → `var _t1 string; if x > 0 { _t1 = "pos" } else { _t1 = "neg" }; s := _t1`
- [x] `val v = if (c) f() else return` emits no assignment in the `return` branch
- [x] `g(a(), if (c) b() else d())` calls `a` before `b`/`d` (temporary for `a()` when needed), asserted in `.out`
- [x] `if` used as statement allocates no temporary
- [x] No unused temporaries (Go "declared and not used")
- [x] `./gradlew goldenTest` green incl. new cases
- [x] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: `ReturnableBlockTransformer`, `FinallyBlocksLowering` shape (backend.common) for returnable blocks
- pitfall: Go unused variable error if the value is discarded; never emit `_tN` for Unit-typed branches
- pitfall: temporaries inside loop conditions (`while (if ...)`) must be re-evaluated each iteration; lower to `for { ...; if !cond { break } }`
- pitfall: `else if` chains must not nest temporaries per level; reuse one `_tN`
- `Unit`-typed `if` branch values as function-literal results: see S1-07
- dialect.md: none unless evaluation order differs from Kotlin

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `ExpressionToStatementLowering` (backend/lower, registered in `Phases` as the only pass) rewrites value-producing `if`/`when`/blocks into statements with per-function `_t<n>` temporaries (`TempNames`, numbered top to bottom after lowering). Handles Nothing branches (no assignment), shared temporary for else-if chains, left-to-right evaluation (earlier impure operands spilled; reads of `val`s/temporaries/unassigned `var`s are not), lazy conditions of later branches (nested into `else`), `while` conditions that need statements (`for { ...; if !c { break } }`), `&&`/`||` stay operators unless an operand needs statements, synthetic blocks (when subject, `i++`/`++i`) flattened with temporaries renamed `_t<n>`, unused `i++` collapsed to a plain increment. Source offsets of the originating expression are copied to all created IR, so `//line` mapping holds. IrToGo prints a `while (true)` as `for {`. Goldens expr_if, expr_when, expr_order; `ExpressionLoweringTest` covers the acceptance criteria (no temporary for statement-`if`, no unused temporaries, spill order).
- Deviations from ticket/spec (+ ADR link): none. `lower/Phases.kt` of the ticket is the existing `backend/Phases.kt`. `ReturnableBlockTransformer` was evaluated: returnable blocks only appear with inlining (S2-01), so this pass does not handle `IrReturnableBlock` yet (IrToGo reports it as unsupported). `run { }`-style blocks cannot be tested yet (no `run` / lambdas in the stdlib, S1-07/S2-01); plain `IrBlock`/`IrComposite` values are handled.
- Findings / open questions added to docs/open-questions.md: Q41 (redundant `when` subject temporary left to S1-03, closure assignment vs spill check for S1-07, reserve `_t<n>` names in S1-10).
- Verification: `mise exec -- ./gradlew build` and `./gradlew check` green: goldenTest expr_if, expr_when, expr_order, primitives, int_overflow, fib, hello, debug fib, panic PASS, int64_semantics SKIP (unchanged); `:compiler:driver:test` incl. new `ExpressionLoweringTest` and the extended `LineCoverageTest`; generated `.go` files are gofmt clean and `go vet` clean (checked by the golden runner).
