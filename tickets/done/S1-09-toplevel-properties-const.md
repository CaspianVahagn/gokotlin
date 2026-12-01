# S1-09 · Top-level properties, `const val`

| Field | Value |
|---|---|
| Stage / WP | S1.10 (plan) |
| Depends on | S0-06 |
| Route | drone |
| Spec | docs/spec/03-core-language.md#constraints; plan §2 D22 |

## Goal
Emit top-level `val`/`var` as package-level Go `var` and `const val` as Go `const`.

## Scope
- in: `const val` of primitive/String (typed or untyped const), top-level `val`/`var` with initializers
- in: initialization order across declarations in one file (dependency order, Go package-level init rules)
- in: custom getter on top-level property → function (`getX()` style, unexported/exported per D22)
- out: object/companion properties → S3-03; `lateinit` → S3-01; `by lazy` → S3-16; cross-file init order guarantees beyond Go's dependency analysis → finding
- out: initializers that throw at package init → S4-02

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/TopLevelPropertyLowering.kt` (new) – property → var/const/getter
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/DeclCodegen.kt` (extend) – `const`/`var` blocks
- `tests/golden/toplevel_props.kt` + `.out` + `.go` (new)

## Acceptance criteria
- [x] `const val MAX = 10` → `const MAX = 10` (unexported if private, see S1-10)
- [x] `val greeting = "hi " + name()` → `var greeting = "hi " + name()`
- [x] `var counter = 0` mutated from functions works
- [x] Order-dependent initializers (`val b = a + 1` declared before `a`) produce correct output (Go dependency order)
- [x] `const` with non-constant-capable type is emitted as `var`
- [x] `./gradlew goldenTest` green incl. new cases
- [x] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: `PropertiesLowering`, `ConstEvaluationLowering`
- pitfall: Go const typing (`const X = 1 << 40` untyped overflow into int32 contexts; use typed const matching D1-D6)
- pitfall: Go unused package-level vars are allowed, but unused imports are not
- pitfall: side-effecting initializer order differs from Kotlin textual order; document
- dialect.md: top-level property initialization order

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: Top-level properties in `IrToGo.property`: `const val` with a literal initializer is a Go `const` (typed when Go's default type would differ), other properties are package `var`s, default accessors vanish (reads/writes of the variable, `counter++` / `+=` print natively), custom accessors are `getX()` / `setX(v)` functions with `field` as the package variable. An initializer that needs statements becomes `var x = func() T { ...; return v }()` (`ExpressionToStatementLowering.initializer`, origin `GOKT_INIT_FUNC`). Package initialisation follows Go dependency order (documented in `docs/dialect.md`, asserted by the golden: `derived` is 6). The Q48 spill rule now covers `var` properties and array elements. Golden `toplevel_props`.
- Deviations from ticket/spec (+ ADR link): Dialect decision applied as briefed: Go dependency order wins over Kotlin textual order. A direct forward reference (`val b = a + 1` before `val a`) is a Kotlin compile error, so the golden uses `val derived = next()` with `fun next() = base + 1`. Names are the Kotlin names (S1-10 owns export/escaping); `lower/TopLevelPropertyLowering.kt` and `codegen/DeclCodegen.kt` were not created (the work is in `IrToGo` and `ExpressionToStatementLowering`). `const val` reads are inlined by fir2ir, so the emitted `const` is never referenced (Q50).
- Findings / open questions added to docs/open-questions.md: Q48 row updated; Q50 (const inlined), Q54 (naming/clash/cycle checks).
- Verification: `mise exec -- ./gradlew build` pass; `./gradlew check` pass (27 PASS incl. new `defaults_regression`, `args`, `args_order`, `toplevel_props`, `templates`; `int64_semantics` SKIP); `cd rt && gofmt -l . && go vet ./... && go test ./...` pass; new unit tests in `CallLoweringTest`; `LineCoverageTest` extended with the five cases (and with `var` / `const` declarations and the literals that initialise them). Changed existing goldens: `primitives.go` only (`println` of Double/Float now goes through `rt.FormatDouble` / `rt.FormatFloat`, Q39; its `.out` is unchanged).
