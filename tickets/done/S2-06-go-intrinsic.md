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
- in (added while implementing): `into` / `statement` templates (assignment and call statements), `$R` / `$T<n>` type placeholders, vararg expansion, constructors and property getters as intrinsic targets (S2-03 needs them)

## Deliverables
- `stdlib/src/kotlin/GoIntrinsic.kt` (new) – `annotation class GoIntrinsic(val target: String)`
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/IntrinsicLowering.kt` (new) – IrCall → `GoIntrinsicCall` node
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/IntrinsicCodegen.kt` (new) – template expansion, import registration
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/ImportCollector.kt` (extend)
- `tests/golden/intrinsic.kt` + `.out` + `.go` (new) – uses a test-only stdlib intrinsic (`strings.ToUpper`)
- `tests/golden/intrinsic_template.kt` + `.out` + `.go` (new) – template with repeated placeholder
- `tests/golden/intrinsic_missing.kt` + `.err` (new) – negative: unmapped body-less function

## Acceptance criteria
- [x] `"a".uppercase()` (test intrinsic) → `strings.ToUpper("a")`, import `"strings"` present once, no wrapper function
- [x] Template `"$0[$1:]"` with a side-effecting `$0` evaluates it once
- [x] Two intrinsics from the same package yield one import
- [x] Unused import never emitted
- [x] Negative case produces diagnostic with `.kt:line:col` (matches `.err`)
- [x] `./gradlew goldenTest` green incl. new cases
- [x] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- reuse: none in Kotlin repo; closest is JS `@JsName`/`js("...")` handling in backend.js
- pitfall: package-name collisions with Kotlin locals (`strings := ...`); S1-10 naming must treat imported package names as reserved in scope
- pitfall: Go unused variable if a template drops an arg; still evaluate for side effects via `_ = `
- pitfall: Go has no generic methods; intrinsics are package functions only (generic ones: explicit type args or inference)
- dialect.md: document `@GoIntrinsic` as stdlib-internal, not user API (user-facing Go calls come from bindings S5)

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `@GoIntrinsic(target, into = "", statement = false)` (`stdlib/src/gokotlin/Intrinsics.kt`) replaces `@GoBuiltin` (`println`/`print` migrated, no alias kept). `Builtins.intrinsic` reads it (a fake override takes the mapping of the declaration it comes from), `CalleeKind.GoIntrinsic` carries an `IntrinsicSpec`. `codegen/IntrinsicCodegen.kt` parses the target as a small Go expression (calls, selectors, index/slice, operators, composite literals, `$0`..`$n`, `$*`, `$R`, `$T<n>`, `` `a/b`.Name ``) while it substitutes the arguments, so precedence and parentheses come from the Go printer; a bare `pkg.Func` is a call with all arguments. Packages are registered in the file's `ImportRegistry` when a template is expanded (one import per package, alias on a collision, none when unused). `lower/IntrinsicLowering.kt` (after `DefaultArgsLowering`) moves an argument into a `_t<n>` when the template writes it twice, drops or evaluates-for-effect an argument it does not write, and keeps Kotlin's order when the template reorders. A body-less function without a mapping is an error at the call with `.kt:line:col`. `String.uppercase()` / `lowercase()` are the first real users (S2-07 owns the rest of the String API).
- Deviations from ticket/spec: the annotation stays in `stdlib/src/gokotlin/Intrinsics.kt` (package `gokotlin.internal`, beside the marker it replaces), not `stdlib/src/kotlin/GoIntrinsic.kt`; no `GoIntrinsicCall` IR node (the `IrCall` is expanded directly by `IrToGo`); no `ImportCollector.kt` (the existing `ImportRegistry` in `goast` already does registration, dedup and aliasing); goldens are `intrinsic`, `intrinsic_template`, `intrinsic_missing` (the template and negative cases declare their own body-less test functions in the golden source, the stdlib carries only the real `uppercase` / `lowercase`); `GoNameRules.IMPORT_QUALIFIERS` extended with the standard packages templates name (`slices maps sort cmp utf8 unicode bytes rand time sync bufio io`).
- Findings / open questions added to docs/open-questions.md: Q63 (statement templates have no value), Q70 (intrinsics are never pure for the evaluate-once analysis)
- Verification: `./gradlew build`, `./gradlew check` (44 PASS, int64_semantics SKIP; no existing golden changed), `IntrinsicTest` (template language, import dedup, no leftover calls), `(cd rt && go vet ./... && go test ./...)`, spec-lint 0 errors.
