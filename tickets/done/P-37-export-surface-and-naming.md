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
- [x] `export_overload_unnamed` and `export_name_clash` give the expected `.err`; the same Kotlin with `@GoName` builds.
- [x] `export_goname` golden `.go` shows the chosen names at the declaration and every use (including another Kotlin package in `export_naming`).
- [x] `./gradlew interopTest -Pcase=export_naming` is green: `go test ./...` passes against the generated library.
- [x] All existing goldens and e2e cases unchanged (`./gradlew check e2eTest`), or the churn is listed with the reason.
- [x] Definition of Done (CLAUDE.md) satisfied; Q55, Q86 marked resolved with the ADR link.

## Notes
- Spike: `Counter_2` arose from `class Counter` + top-level `var counter` (`/tmp/p01`); `Hidden()` from `internal fun` in a multi-package project.
- `GoName` is the existing stub annotation (`stdlib/src/gokotlin/GoName.kt`); stub generation and `GoStubs.kt` read it, keep them working (`StubGeneratorTest`).

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->

## Completion note
- Date: 2026-12-04
- Summary: **Export mode.** `GoNaming(exportCheck)` (driver option `Driver.compile(exportCheck)`, `IrToGo(exportCheck)`, `gokt build --export-check`, `Gokt.build(exportCheck)`, part of the build digest; golden marker `<case>.export`; `E2eRunner --export-check`) reports with `file.kt:line:col` an exported overload (`exported overload `show` has the Go names Show_Int, Show_String: name all but one with @GoName`, also member functions and constructors) and an exported name that only got free by a number (Q86: `Counter_2`), once per group, in source order; the Q56 warning of such a rename is not printed twice. Without the option the same sources build with the mangled names (golden `export_mangled`, no churn). Private overloads and members of a non-exported class are not checked. **`@GoName("X")`** (the stub annotation, ADR-0030 #4): `explicitName` in `GoNames.kt` for top-level functions (extensions too), properties (a property with custom accessors names `GetX` / `SetX`), classes (the names made of the class name follow: `NewPt`, `PtBase`, enum `PtRed`), objects (the value), constructors, members (methods, fields, accessors, generic members that are lifted to `Box_map`), companion members; it is an entry that is `fixed` and `explicit`, so every reference agrees and an unannotated overload keeps the plain name. Diagnostics: stub-only parameters, no name, a keyword, not an identifier, not exported (lower case first letter), a duplicate (`already the Go name of ...`), a name the compiler or a supertype holds, an override (takes the name it overrides); a warning on a private declaration. `GoStub.of` now reads the annotation only on `external` declarations, so a user `@GoName` is not taken for a binding stub. `internal` in a multi-package project stays exported (#2) and `GoNaming.internalExports` lists it for P-43. **Harness:** `./gradlew interopTest` (root alias + `:tests:runner:interopTest`, in `check`) runs `E2eRunner --e2e tests/interop --export-check --determinism`: build in export mode, build again with `--no-cache` and compare `gen/` byte for byte, `go test -race`. `tests/interop/export_naming` (Kotlin packages `core` and `api`, a Go test that names every exported name, implements a Kotlin interface from Go and calls the internal `Hidden()`; `api` calls the renamed and the internal declarations from another Kotlin package).
- Deviations from ticket/spec (+ ADR link): ticket text said "error"; ADR-0030 #3 (owner) makes it an error **only in export mode**, so the goldens `export_overload_unnamed` / `export_name_clash` carry `.export` and the twin `export_mangled` pins the normal build. Decisions #1, #2, #4, #14 as recommended. The determinism check is a runner check on every interop project (not a project of its own).
- Findings / open questions added to docs/open-questions.md: Q337 to Q342; Q55 and Q86 resolved.
- Tests: goldens `export_overload_unnamed`, `export_name_clash` (negative, `.export`), `export_mangled` (positive, no export), `export_goname` (positive, `.export`: function, extension, property, class, constructor, members, companion, lifted generic member, interface member, object), `export_goname_invalid` (negative); `ExportNamingTest` (driver); `CliTest` `build --export-check`; interop `export_naming`. IDE probe: `ide-golden-export_goname` and `ide-golden-export_mangled` show no `e: file:` line.
- Docs: `docs/dialect.md` (Names, new chapter "Export to Go", `gokt build --export-check`, unsupported list), `docs/spec/07` (`.export`, `interopTest`), `stdlib/src/gokotlin/GoName.kt` (the user meaning), `.gitignore` (`tests/interop/*/gen/`).
- Golden churn: none in existing cases (the comment line of `naming_overloads.kt` changed, its `.go` is unchanged).
- Verification (2026-12-04): `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` BUILD SUCCESSFUL; `./gradlew interopTest` PASS (`export_naming`); rt `gofmt -l`, `go vet`, `go test -race` clean; `./gradlew :cli:installDist` and `./gradlew -p gradle-plugin check` BUILD SUCCESSFUL.
