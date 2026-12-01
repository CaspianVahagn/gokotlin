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
- [ ] `const val MAX = 10` → `const MAX = 10` (unexported if private, see S1-10)
- [ ] `val greeting = "hi " + name()` → `var greeting = "hi " + name()`
- [ ] `var counter = 0` mutated from functions works
- [ ] Order-dependent initializers (`val b = a + 1` declared before `a`) produce correct output (Go dependency order)
- [ ] `const` with non-constant-capable type is emitted as `var`
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: `PropertiesLowering`, `ConstEvaluationLowering`
- pitfall: Go const typing (`const X = 1 << 40` untyped overflow into int32 contexts; use typed const matching D1-D6)
- pitfall: Go unused package-level vars are allowed, but unused imports are not
- pitfall: side-effecting initializer order differs from Kotlin textual order; document
- dialect.md: top-level property initialization order

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
