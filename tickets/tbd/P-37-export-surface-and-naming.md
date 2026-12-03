# P-37 · Export 1: surface, names, `@GoName`, interop harness

| Field | Value |
|---|---|
| Stage / WP | S6.1, S6.2, S6.7 (plan) |
| Depends on | ADR-0030 decisions #1 #2 #3 #4 #14 (owner) |
| Route | scout |
| Spec | docs/adr/0030-export-to-go.md (sections 2, Research), gokotlin-implementation-plan.md S6, docs/open-questions.md (Q55 Q86 Q282 Q284 Q285 Q293) |

## Goal

**ADR-0030 #3 decided 2026-12-03:** exported overloads / disambiguated names are a compile error **only when exporting** (`gokt export`, `api-dump`/`api-check`); `gokt build` keeps the mangling. The check lives in the naming pass and is switched on by the export commands (P-43, P-44).
A Go consumer can rely on the exported names of a library: an exported name that the compiler would have to disambiguate is an error, `@GoName("X")` fixes it, and the first interop case with a Go test exists.

## Open decisions
Wait for the owner's answer in ADR-0030 ("Open decisions (owner)"); the recommendation is assumed below.

| # | Question | Options | Assumed (recommendation) |
|---|---|---|---|
| 1 | What is exported | A `public` as D22; B `@GoExport` opt-in; C packages in `gokt.yaml` | A: no new syntax |
| 2 | `internal` in multi-package output | A exported + marked; B shim; C flatten; D forbid | A: exported, listed with a mark for P-43 |
| 3 | Overloads / disambiguated exported names | A error; B warning + frozen; C error only in libraries | A for exported names only |
| 4 | Annotation | A reuse `gokotlin.GoName(name)`; B new `@GoExportName` | A: reject `pkg`, `recv`, ... in user code |
| 14 | Extension / generic-member / companion names | A keep `String_shout`, `Box_map`; B PascalCase tail | A: keep, `@GoName` renames |

## Scope
- in: diagnostics `file.kt:line:col: error: exported overload 'show' has the Go names Show_Int, Show_String: name each with @GoName` and the same for an exported name that gets `_2` (Q86); `@GoName("ParseUser")` on top-level functions, class members, properties, classes and constructors takes effect in `GoNaming` (every reference agrees); `@GoName` argument must be an exported Go identifier and unique (diagnostic); stub-only parameters of `GoName` rejected in user code; private / internal overloads keep the mangling (no golden churn); `internal` marked so P-43 can list it; the `tests/interop` harness (a Gradle task `interopTest` = `E2eRunner --e2e tests/interop`, the layout of `tests/e2e/<name>`: Kotlin sources, `go.mod`, a Go `_test.go` that imports `<module>/gen/<pkg>`); determinism case (S6.7): build twice, `diff -r`.
- out: `@Throws` (P-39), default-argument variants (P-38), `api.txt` (P-43), moving the output (P-44).

## Deliverables
- `compiler/backend/.../codegen/GoNames.kt`: the `@GoName` override and the exported-name check (diagnostics through the usual `GoktDiagnostic`).
- `stdlib/src/gokotlin/GoName.kt`: document the user meaning of `name`.
- `tests/golden/export_overload_unnamed` (negative, `.err`), `tests/golden/export_name_clash` (negative, `Counter` class + `counter` var in a public position), `tests/golden/export_goname` (positive, with `.go`, `.out`), `tests/golden/export_goname_invalid` (negative: lower-case name, duplicate, stub parameter).
- `tests/interop/export_naming/` (new: Kotlin library in two packages, Go test calls every exported name, a Go `_test.go` asserts the names compile; `internal` is called from the other Kotlin package).
- `tests/interop/export_determinism` or a runner check: two builds, byte-identical `gen/`.
- `docs/dialect.md`: naming section (rule instead of "will need `@GoName`"), new chapter "Export to Go" (start).
- `build.gradle.kts` / `tests/runner`: `interopTest` task and `check` wiring.

## Acceptance criteria
- [ ] `export_overload_unnamed` and `export_name_clash` give the expected `.err`; the same Kotlin with `@GoName` builds.
- [ ] `export_goname` golden `.go` shows the chosen names at the declaration and every use (including another Kotlin package in `export_naming`).
- [ ] `./gradlew interopTest -Pcase=export_naming` is green: `go test ./...` passes against the generated library.
- [ ] All existing goldens and e2e cases unchanged (`./gradlew check e2eTest`), or the churn is listed with the reason.
- [ ] Definition of Done (CLAUDE.md) satisfied; Q55, Q86 marked resolved with the ADR link.

## Notes
- Spike: `Counter_2` arose from `class Counter` + top-level `var counter` (`/tmp/p01`); `Hidden()` from `internal fun` in a multi-package project.
- `GoName` is the existing stub annotation (`stdlib/src/gokotlin/GoName.kt`); stub generation and `GoStubs.kt` read it, keep them working (`StubGeneratorTest`).

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->
