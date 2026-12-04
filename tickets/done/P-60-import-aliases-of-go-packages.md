# P-60 · `import go.x.y.name as Alias` and qualified Go names are not bound

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; found by P-51, the native launcher) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; docs/adr/0033-native-gokt-launcher.md (Consequences: gaps found while writing the front end become tickets) |

## Goal
A Go package that is only reached through an `as` import or a fully qualified name is bound like one that is imported plainly.

## Scope
- in: the binder's scan of the imports (`GoBindings.stubsFor`): `import go.compress.gzip.newReader as gzipReader` (an alias of a member), `import go.path.filepath as fp`-style aliases of a package, and a reference `go.compress.gzip.newReader(f)` in the body when `go.compress.gzip` is imported nowhere
- out: new Go bindings, other import forms

## Deliverables
- the binder (`compiler/driver`), a golden case `import_alias_go`, `docs/dialect.md` (Go binding stubs)

## Acceptance criteria
- [ ] a golden case imports a Go function twice from two packages that export the same name (`archive/tar.NewReader` and `compress/gzip.NewReader`) with an alias for each and compiles; a qualified name of a bound package works without an import
- [ ] an unbound package in an alias import is an error with `.kt:line:col`, never `Unresolved reference 'compress'` only
- [ ] `launcher/` uses the feature where it worked around the gap (see Notes), `./gradlew launcherSync` and `launcherCheck` stay green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-51 (`launcher/src/main/kotlin/Archive.kt`): `import go.compress.gzip.newReader as gzipReader` gave `error: Unresolved reference 'compress'` and the package was not in `build/gokt/bindings`; the launcher imports a type of the package (`import go.compress.gzip.Reader`) only to make the binder see it and calls `go.compress.gzip.newReader(f)` fully qualified. Two packages with a function of the same name (`newReader`, `newWriter`) cannot otherwise be told apart.

## Completion note
- Date: 2026-12-04
- Summary: `GoBindings` scan finds `import go.x.y.n as A` and qualified `go.x.y.n` names; `Driver` rewrites `Unresolved reference 'go'` of an unbound name into `the Go package of '...' is not bound`. Goldens `import_alias_go`, `go_import_unbound`; unit test `GoImportScanTest`. Q384.
- Deviations: the criterion "`launcher/` uses the feature" is not done: the brief excluded `launcher/` (follow-up P-73, Q385). `launcher/` not changed (brief); follow-up P-73 (Q385).
- Findings / open questions added to docs/open-questions.md: Q380 to Q385. New tickets: P-73 to P-76.
- Verification: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest interopTest`, `(cd bind && go vet ./... && go test ./...)`, `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` green; IDE probe on the new goldens shows no `e: file:` line.
