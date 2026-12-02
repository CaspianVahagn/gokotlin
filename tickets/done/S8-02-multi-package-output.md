# S8-02 · Multi-package output for `gokt build`

| Field | Value |
|---|---|
| Stage / WP | S8.2 (plan) |
| Depends on | S8-01 |
| Route | scout |
| Spec | docs/spec/07-test-harness-and-cli.md#gokt-build--gokt-run-s8-01-lite |

## Goal
A project with several Kotlin packages compiles to several Go packages: Kotlin package `a.b` -> Go package `<module>/gen/a/b`.

## Scope
- in: backend emits one Go package per Kotlin package (package clause, cross-package references with imports and exported names, `internal`/`private` visibility across packages); `Driver.compile` writes each package to its directory; `ProjectLayout` drops the single-package limit; the program stays `gen/cmd/<name>`
- out: export naming rules (S6); incremental builds

## Deliverables
- `compiler/backend` – package-aware naming and imports (new/changed)
- `compiler/driver`, `cli/.../ProjectLayout.kt` – per-package output
- `tests/cli/multi_package/` fixture and a CliTest case

## Acceptance criteria
- [x] a fixture with packages `app` and `app.util` runs through `gokt run` and prints the expected output
- [x] two files with `fun main` in different packages are still an error (or select by package), documented
- [x] `./gradlew check :cli:test e2eTest` green; `gofmt -l gen` empty, `go vet` clean
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Q167 records the lite limit (all sources one Go package); `IrToGo(packageName)` and `Driver.compile(packageName)` are the single-package hooks of S8-01.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: `gokt build` maps each Kotlin package to a Go package (`a.b` -> `gen/a/b`, import path `<module>/gen/a/b`, package name `b`; the program stays `gen/cmd/<name>`). Backend: `GoNaming(files, PackageMap)` resolves names per Go package (sorted), hands out `qualifier.Name` strings (`QualifiedName`) for declarations of another package while a file is generated (`inFile`, registering the import with the `ImportRegistry`), and exports `internal` in multi-package projects; `IrToGo(..., packages)` sets the package clause per file. `Driver.compile(packages = (kotlinPackage) -> PackageTarget)` writes each package to its directory and reports a package that imports `main` or an import cycle. `ProjectLayout` drops the single-package limit. Fixture `tests/cli/multi_package` (packages `app`, `app.util`, `app.model`: functions, extension, generic class, object, enum, top-level var/const, interface, same name in two packages) and three CliTest cases.
- Deviations from ticket/spec (+ ADR link): `internal` is exported only when the project has several Kotlin packages (keeps D22 and every golden unchanged); a class extending an open class or implementing an interface with default bodies of another package is a diagnostic (Q174). No ADR: the plan's D22 is unchanged for single-package output; documented in docs/dialect.md and spec 07.
- Findings / open questions added to docs/open-questions.md: Q174 (Q167 resolved)
- Verification: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` green (143 golden + debug, 4 e2e, CliTest incl. `gofmt -l gen` and `go vet ./gen/...` empty on the fixture and a byte-identical second build).
