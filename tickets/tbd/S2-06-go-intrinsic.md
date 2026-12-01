# S2-06 · `@GoIntrinsic` mechanism

| Field | Value |
|---|---|
| Stage / WP | S2.x (plan: S2 principle) |
| Depends on | S2-01 |
| Route | scout |
| Spec | docs/spec/03-core-language.md#inline-first-stdlib-s2 |

## Goal
An annotation and codegen path that maps a stdlib function directly onto a Go package function or expression, including import handling.

## Scope
- in: `@GoIntrinsic("strings.ToUpper")` on `external`/bodyless stdlib functions and extension functions; receiver becomes first arg
- in: argument mapping templates for non-trivial forms (e.g. `"len($0)"`, `"$0[$1:]"`); `$n` positional placeholders
- in: automatic Go import insertion + dedup; alias on collision
- in: diagnostic if a non-intrinsic body-less stdlib function is called
- in: pure expression templates evaluate each arg exactly once (temporaries if `$n` is used twice)
- out: concrete function set → S2-07 (strings), S2-10 (math); Go library interop stubs → S5-04/S5-07; `defer`/`go` intrinsics → S5-05

## Deliverables
- `stdlib/src/kotlin/GoIntrinsic.kt` (new) – `annotation class GoIntrinsic(val target: String)`
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/IntrinsicLowering.kt` (new) – IrCall → `GoIntrinsicCall` node
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/IntrinsicCodegen.kt` (new) – template expansion, import registration
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/ImportCollector.kt` (extend)
- `tests/golden/intrinsic.kt` + `.out` + `.go` (new) – uses a test-only stdlib intrinsic (`strings.ToUpper`)
- `tests/golden/intrinsic_template.kt` + `.out` + `.go` (new) – template with repeated placeholder
- `tests/golden/intrinsic_missing.kt` + `.err` (new) – negative: unmapped body-less function

## Acceptance criteria
- [ ] `"a".uppercase()` (test intrinsic) → `strings.ToUpper("a")`, import `"strings"` present once, no wrapper function
- [ ] Template `"$0[$1:]"` with a side-effecting `$0` evaluates it once
- [ ] Two intrinsics from the same package yield one import
- [ ] Unused import never emitted
- [ ] Negative case produces diagnostic with `.kt:line:col` (matches `.err`)
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- reuse: none in Kotlin repo; closest is JS `@JsName`/`js("...")` handling in backend.js
- pitfall: package-name collisions with Kotlin locals (`strings := ...`); S1-10 naming must treat imported package names as reserved in scope
- pitfall: Go unused variable if a template drops an arg; still evaluate for side effects via `_ = `
- pitfall: Go has no generic methods; intrinsics are package functions only (generic ones: explicit type args or inference)
- dialect.md: document `@GoIntrinsic` as stdlib-internal, not user API (user-facing Go calls come from bindings S5)

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
