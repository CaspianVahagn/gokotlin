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
- [ ] `val type = 1; val range = 2` compile to valid Go (`type_`, `range_`), no collision with an existing `type_`
- [ ] `fun foo()` public → `Foo`; `private fun foo()` → `foo`
- [ ] Two private overloads `parse(String)`, `parse(Int)` → `parse_String`, `parse_Int`
- [ ] Local `val len = 3` that shadows builtin still lets generated code call `len(xs)` (rename the local)
- [ ] Naming is deterministic across runs (byte-identical output)
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- pitfall: `main` must stay lowercase `main` in `package main` even if public
- pitfall: capitalizing creates collisions (`foo` and `Foo` in Kotlin); detect and suffix
- pitfall: Go identifiers allow Unicode letters; Kotlin backticked names with spaces must be sanitized
- pitfall: temporaries `_t<n>` namespace reserved; escape Kotlin names starting with `_t` + digits
- dialect.md: document escaping suffix, mangling scheme, export rule

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
