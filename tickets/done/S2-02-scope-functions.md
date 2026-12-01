# S2-02 · Scope functions

| Field | Value |
|---|---|
| Stage / WP | S2.2 (plan) |
| Depends on | S2-01 |
| Route | drone |
| Spec | docs/spec/03-core-language.md#inline-first-stdlib-s2 |

## Goal
Provide `let`, `run`, `with`, `apply`, `also`, `takeIf`, `takeUnless` as inline Kotlin stdlib functions that disappear in output.

## Scope
- in: `T.let`, `T.run`, `run {}` (no receiver), `with(t) {}`, `T.apply`, `T.also`, `takeIf`, `takeUnless`
- in: `it`/`this` references resolved to plain locals; `contract` annotations omitted
- in: nullable chaining `x?.let { }` handled by S3-09 once available; this ticket covers non-null receivers
- out: `x?.let` nil-check lowering → S3-09; lambdas with receiver for user DSLs → S3-15; `use` → S4-04; `lazy` → S3-16; `also`/`apply` on classes beyond basic structs → works once S3-01 lands

## Deliverables
- `stdlib/src/kotlin/Standard.kt` (new) – inline definitions
- `tests/golden/scope_fns.kt` + `.out` + `.go` (new)
- `tests/golden/scope_fns_nested.kt` + `.out` (new) – nested `let`/`run` with shadowed `it`

## Acceptance criteria
- [x] Generated `.go` contains no call to the inlined stdlib function(s) and no closure for inlined lambdas
- [x] `val n = 5.let { it * 2 }` → `it := 5; n := it * 2` (or direct `5 * 2`), no `let` call
- [x] `val s = "a".also { println(it) }` yields `"a"` and prints once
- [ ] ~~`takeIf` / `takeUnless` results~~ need the nullable mapping (`String?`, `Int?`): moved to S3-09; the stdlib functions exist and inline (unit-tested for analysis only)
- [ ] ~~`with(p) { x + y }` on a class~~ moved to S3-01 (no classes yet); `with` on `String` is in `scope_fns`
- [x] Nested `it` shadowing yields distinct Go names
- [x] `./gradlew goldenTest` green incl. new cases
- [x] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- reuse: inline pipeline from S2-01 only; no custom lowering expected
- pitfall: Go unused variable: `also { }` with empty body must not leave `it` declared unused
- pitfall: `run` result typed `Unit` in statement position emits no temp
- pitfall: nested temps and returnable blocks (`return@let`) rely on S2-01 handling
- dialect.md: list supported scope functions

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `stdlib/src/kotlin/Standard.kt` defines `repeat`, `let`, `run` (both), `with`, `apply`, `also`, `takeIf`, `takeUnless` as plain `inline` functions without contracts (the frontend needs no `kotlin.contracts` declarations). Goldens `scope_fns` (`5.let { it * 2 }` is `n := 5 * 2`, `also` prints once, receiver lambdas on `String`) and `scope_fns_nested` (nested `let` with distinct names). Lambdas with receiver work by making the receiver the first ordinary parameter of the lambda before inlining.
- Deviations from ticket/spec: `takeIf`/`takeUnless` goldens moved to S3-09, `with` on a class to S3-01 (their Scope updated).
- Findings / open questions added to docs/open-questions.md: none new (see Q59, Q60 from S2-01)
- Verification: `./gradlew build`, `./gradlew check` pass (see S2-01).
