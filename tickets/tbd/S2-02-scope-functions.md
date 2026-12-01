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
- [ ] Generated `.go` contains no call to the inlined stdlib function(s) and no closure for inlined lambdas
- [ ] `val n = 5.let { it * 2 }` → `it := 5; n := it * 2` (or direct `5 * 2`), no `let` call
- [ ] `val s = "a".also { println(it) }` yields `"a"` and prints once
- [ ] `x.takeIf { it > 0 }` returns value or zero/nil (needs nullable `Int?` → S3-09; for reference types assert here, primitive variant marked pending)
- [ ] `with(p) { x + y }` reads fields via plain selector, no closure
- [ ] Nested `it` shadowing yields distinct Go names
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- reuse: inline pipeline from S2-01 only; no custom lowering expected
- pitfall: Go unused variable: `also { }` with empty body must not leave `it` declared unused
- pitfall: `run` result typed `Unit` in statement position emits no temp
- pitfall: nested temps and returnable blocks (`return@let`) rely on S2-01 handling
- dialect.md: list supported scope functions

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
