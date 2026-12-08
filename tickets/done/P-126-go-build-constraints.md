# P-126 · Go build constraints on generated files: `@file:GoBuild("...")`

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by koktbench (Q483) |
| Depends on | — |
| Route | scout |
| Spec | ADR needed (new file annotation, interplay with stubs / IDE) |

## Goal
A Kotlin file can carry a Go build constraint, so a project selects code per platform, cgo or custom tag exactly as Go does: `@file:GoBuild("cgo && sqlite_cgo")` writes `//go:build cgo && sqlite_cgo` at the top of the generated Go file.

## Scope
- in: the file annotation (expression validated with `go/build/constraint` rules, error otherwise with `.kt:line:col`); two files declaring the same top-level name under complementary constraints must compile (the Kotlin frontend sees both: decide in the ADR, e.g. `expect`/`actual`-like pairing or a Kotlin-side `@GoBuild` + `internal` interface); `gokt build --tags` / `gokt.yaml build.tags` passed to the binding and `go vet` steps; IDE stubs unaffected
- out: per-declaration constraints

## Acceptance criteria
- [ ] ADR written; `docs/dialect.md` + docs site (`interop/`) section with the sqlite driver example
- [ ] golden `go_build_constraint` (header line emitted, gofmt-clean); e2e project with a `cgo`-tagged and a `!cgo`-tagged file selecting a driver name, `go build` with `CGO_ENABLED=0` and `=1` both succeed and print different results
- [ ] Q483 resolved; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
- Date: 2026-12-08
- Summary: `@file:GoBuild("expr")` (stdlib `GoBuild.kt`) writes `//go:build expr` after the `// Code generated` header (`GoFile.buildConstraint`, Printer, IrToGo). `gokotlin.goast.BuildConstraint` parses the Go grammar. `Driver.compile` reads the constraints (`BuildTags`), enumerates the combinations of tags (one GOOS, one GOARCH, `unix` derived, others free, max 256), compiles each distinct file selection as a program of its own and writes every file, so `gen/` does not depend on tags. Malformed expression: `.kt:line:col` diagnostic (driver pre-scan and backend). Docs: dialect.md, docs site `interop/build-constraints`, ADR-0042.
- Deviations from ticket/spec (+ ADR link): no `gokt build --tags` / `build.tags` (ADR-0042 item 4: not needed with option b; binder tags and the IDE view are P-128).
- Findings / open questions added to docs/open-questions.md: Q483 resolved; follow-up P-128.
- Verification: see the scout report (build, goldenTest go_build_constraint*, e2eTest build_tags, check).
