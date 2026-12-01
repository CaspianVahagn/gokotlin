# S1-10 · Naming: keyword escaping, export case, overload mangling

| Field | Value |
|---|---|
| Stage / WP | S1.11 (plan) |
| Depends on | S0-06 |
| Route | drone |
| Spec | gokotlin-implementation-plan.md §3.2 and D22; docs/spec/01-pipeline.md#lowering-order |

## Goal
One deterministic naming pass: Go keyword escaping, visibility-driven capitalization, and mangled internal overloads.

## Scope
- in: escape Go keywords (`type func range go chan select defer map package var const interface struct fallthrough goto default switch case import`) with a suffix, e.g. `type_`
- in: `public` → Exported (capitalized), `internal`/`private` → unexported (D22)
- in: internal/private overloads mangled deterministically (`parse_String`, `parse_Int`)
- in: extension function names `<Receiver>_<name>` (unexported) hook; collisions across files in a package
- in: predeclared identifiers shadowing (`len`, `string`, `int`, `error`, `nil`, `true`) escaped when used as Kotlin names
- out: public overloads require `@GoName` diagnostic → post-POC (S6/S8); extension codegen → S3-10; member/receiver naming → S3-01

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/NamingLowering.kt` (new) – assigns Go names to declarations and references
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/GoNames.kt` (new) – keyword/predeclared set, escape fn, export rule
- `tests/golden/naming.kt` + `.out` + `.go` (new)
- `tests/golden/naming_overloads.kt` + `.out` (new)

## Acceptance criteria
- [x] `val type = 1; val range = 2` compile to valid Go (`type_`, `range_`), no collision with an existing `type_`
- [x] `fun foo()` public → `Foo`; `private fun foo()` → `foo`
- [x] Two private overloads `parse(String)`, `parse(Int)` → `parse_String`, `parse_Int`
- [x] Local `val len = 3` that shadows builtin still lets generated code call `len(xs)` (rename the local)
- [x] Naming is deterministic across runs (byte-identical output)
- [x] `./gradlew goldenTest` green incl. new cases
- [x] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- pitfall: `main` must stay lowercase `main` in `package main` even if public
- pitfall: capitalizing creates collisions (`foo` and `Foo` in Kotlin); detect and suffix
- pitfall: Go identifiers allow Unicode letters; Kotlin backticked names with spaces must be sanitized
- pitfall: temporaries `_t<n>` namespace reserved; escape Kotlin names starting with `_t` + digits
- dialect.md: document escaping suffix, mangling scheme, export rule

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `codegen/GoNames.kt` (`GoNameRules` + `GoNaming`) is the single naming authority. Built once per Go package from the user files before codegen (declaration order, no unordered iteration): top-level functions, custom accessors and package variables get export case by visibility (`main` stays), keyword / predeclared / `init` / `_t<n>` escape with suffix `_`, backtick sanitising, overload mangling by parameter types (`parse_String`), and clashes (`foo`/`Foo`, property vs function, cross-file) resolved by `_2`, `_3`. Locals are mapped per top-level declaration (keyword, predeclared, import qualifier, `_t<n>`, and package-level Go names are escaped). `IrToGo` and `Builtins` (`PropertyRead/Write` now carry the `IrProperty`) use it for declarations and references (calls, property reads/writes, function references); the old per-file `checkNames` is gone; `ImportRegistry` is seeded with the package-level names. Goldens: new `naming`, `naming_overloads`, `unicode_strings`; every existing `.go` regenerated (names only, 327 insertions = 327 deletions apart from the new files); `tests/debug/break.dlv.expect` now expects `main.Fib`. Driver unit tests: sources made `private` where only the lowering shape matters, expectations for exported names updated, clash test rewritten. Q52 fixed: `BasicLit.quote` works on code points (`\U0001f600`), lone surrogates throw there and are reported by `IrToGo` as a diagnostic (`BasicLit.hasLoneSurrogate`); `QuoteTest`, golden `unicode_strings`, `CallLoweringTest`.
- Deviations from ticket/spec (+ ADR link): no `lower/NamingLowering.kt`: naming needs no IR rewriting, a single symbol -> name table in `codegen/GoNames.kt` is used by codegen instead (as the brief suggested). Public overloads are mangled (no `@GoName` diagnostic, post-POC as the ticket says). No ADR needed.
- Findings / open questions added to docs/open-questions.md: Q55 (public overloads need `@GoName` in S6), Q56 (silent rename on clash, no warning level), Q57 (Kotlin packages ignored, one Go package), Q58 (locals renamed on any package-level clash, static qualifier list); Q41, Q52, Q54 updated to resolved.
- Verification: `./gradlew build` pass, `./gradlew check` pass (30 PASS incl. debug cases, int64_semantics SKIP), goldenTest run twice: `git diff --stat tests/` identical.
