# 0042 · Go build constraints on generated files: `@file:GoBuild`

## Status

Accepted (P-126, Q483).

## Date

2026-12-08

## Context

A Go program picks code per platform or per tag with `//go:build` lines: `driver_purego.go` (`//go:build !cgo`, `modernc.org/sqlite`) and `driver_cgo.go` (`//go:build cgo`, `github.com/mattn/go-sqlite3`) each define the driver name and DSN. koktbench wanted the same from one gokotlin source. The annotation is easy. The hard part: two Kotlin files that declare the same top-level name are a redeclaration for the Kotlin frontend, although Go only ever sees one of them.

## Decision

1. **`@file:GoBuild("expr")`** (class `gokotlin.GoBuild`, `@Target(FILE)`, once per file) writes `//go:build expr` between the `// Code generated` comment and the package clause (blank lines around it, as Go requires). `expr` is the Go grammar (`!`, `&&`, `||`, parentheses, tags of letters, digits, `_`, `.`; `!` before `&&` before `||`), parsed by `gokotlin.goast.BuildConstraint`. A malformed expression is `file.kt:line:col: error: @GoBuild("..."): <reason>`; nothing is generated.
2. **Compile every combination that a Go build can select, write every file** (option b of the ticket). The driver collects the constraints, enumerates the combinations of the tags that occur (at most one GOOS and one GOARCH hold at a time, `unix` follows GOOS, every other tag such as `cgo` or a custom one is free; at most 256 combinations, else an error), and derives for each the list of files it selects (files without constraint always). Each *distinct* list is analysed, lowered and generated as a program of its own, so two files with complementary constraints never meet in one frontend run. The unconstrained files and the constrained files of the first selection are written by the first pass; a later pass writes only the constrained files no earlier pass wrote. A file that is correct in no selection, or a name clash between selections, is a diagnostic with a note naming the selection.
3. **`gen/` does not depend on tags.** The output is the same for every `go build -tags ...` and for `CGO_ENABLED=0` and `=1`: the Go toolchain decides, as it does for handwritten Go. Rejected: (c) compile only the files for the active tags and write per tag set. It makes `gen/` change with `--tags`, a committed `gen/` would hold one variant, and the non-selected variant is never type checked by gokotlin.
4. **No `--tags` / `build.tags`.** Nothing in the pipeline needs them: the build cache digest already covers the sources, and the Go tags are chosen at `go build` / `go run` / `go test` time (`GOFLAGS=-tags=...`, `CGO_ENABLED`). Passing tags to the binder (`go list` sees the files of dependencies per tag) is a separate problem, follow-up P-128.
5. **Limits.** The files of one selection share the Kotlin package and must not clash; two constrained files that would write the same `.go` name need different Kotlin file names. Types, not just functions, can be declared per constraint, but the code that uses them is checked in every selection, so it must compile against each. The IDE (the Kotlin plugin) sees all files at once and reports the redeclaration; the compiler does not (P-128 looks at that). `.gokt-marks` of `internal`/`protected` exports comes from the last pass.

## Consequences

Golden `go_build_constraint` (header line, gofmt clean), `go_build_constraint_unsupported` (diagnostic), unit tests `BuildConstraintTest`, `BuildTagsTest`, e2e `build_tags` (`go build` with `CGO_ENABLED=0` and `=1`, `GOOS=windows`; different programs from one source). Compile time grows with the number of distinct selections, that is the number of mutually exclusive groups multiplied.
