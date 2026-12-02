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
- [ ] a fixture with packages `app` and `app.util` runs through `gokt run` and prints the expected output
- [ ] two files with `fun main` in different packages are still an error (or select by package), documented
- [ ] `./gradlew check :cli:test e2eTest` green; `gofmt -l gen` empty, `go vet` clean
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Q167 records the lite limit (all sources one Go package); `IrToGo(packageName)` and `Driver.compile(packageName)` are the single-package hooks of S8-01.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
