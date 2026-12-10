# P-165 · Diagnostic for `import go.crypto.sha256` (a Go package as a qualifier) (GK-028)

| Field | Value |
|---|---|
| Stage / WP | diagnostics, genki findings 2026-12-10 |
| Depends on | — |
| Route | drone |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-028"; owner decision 2026-12-10: diagnostic only this round |

## Goal
`import go.crypto.sha256` reports one error: `Go packages are imported with .* or by member: import go.crypto.sha256.* or import go.crypto.sha256.new`, at the import, and the follow-on `Unresolved reference 'sha256'` errors in the file are suppressed (or reduced to one).

## Scope
- in: diagnostic rewrite (where Kotlin's `Packages cannot be imported` is mapped to a gokt diagnostic).
- out: synthetic package objects for qualified calls (add a Q row / ticket).

## Acceptance criteria
- [ ] diagnostic golden `go_package_import_qualifier` (.kt + .err)
- [ ] `docs/dialect.md` interop import paragraph; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `compiler/driver/.../Driver.kt` `goPackageImports` rewrites Kotlin's `Packages cannot be imported.` at an `import go.X.Y` into `Go packages are imported with .* or by member: import go.X.Y.* or import go.X.Y.<member>` and drops the follow-on `Unresolved reference` errors for that name in the file. `GoPackageImportTest` (2 tests), diagnostic golden `go_package_import_qualifier`. `docs/dialect.md`, docs site `interop/calling-go.mdx`.
- Deviations from ticket/spec (+ ADR link): the member form says `<member>`, not a guessed member name.
- Findings / open questions added to docs/open-questions.md: Q502 (synthetic package objects for qualified Go calls, deferred)
- Verification (2026-12-10, stable tree): `goldenTest` 387/388 before the last `.err` was written, then the case PASS; `:cli:test` (CliTest 36/36, InitTest 5/5) PASS; `launcherSync` + `launcherCheck` PASS; `e2eTest` 23/23 PASS; `./gradlew build` PASS.
