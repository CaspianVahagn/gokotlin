# P-186 · `go.work` written by `gokt init --workspace` / `gokt add` lists a `go` line older than its modules (GK-049)

| Field | Value |
|---|---|
| Stage / WP | genki findings, post 0.5.0-alpha (2026-12-10) |
| Depends on | P-169, P-170 |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | genki `docs/gokotlin-findings.md` GK-049 (reproduced 2026-12-10 with go1.27.2: `module . listed in go.work file requires go >= 1.26.0, but go.work lists go 1.26`) |

## Goal
`go.work` always lists the highest `go` directive of the modules it uses, so plain `go build` / `go vet` / gopls accept the workspace.

## Scope
- in: `gokt init --workspace`, `gokt add app|lib`, P-170's created `go.work`: compute the `go` line as the maximum of the listed modules' `go` directives (`1.26.0` > `1.26`, Go's version ordering), and raise it when a module with a newer line is added
- in: JVM CLI and native launcher identical (`launcherCheck`)

## Acceptance criteria
- [ ] test: a module with `go 1.26.0` added to a workspace gives `go 1.26.0` in `go.work`, and `go build ./...` inside the module works with GOWORK on
- [ ] refusal / idempotence rules of P-169 kept
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-11
- Summary: `BuildFiles.compareGoVersions` (Go's `go/version.Compare` ordering, a port of `internal/gover`: `1.26 < 1.26rc1 < 1.26.0 < 1.26.1`, pre-1.21 missing patch = `.0`, invalid lowest), `goDirective`, `goWorkGo` (raise the `go` line, never lower, add one at the top when missing) in `cli/.../BuildFiles.kt` and `launcher/src/main/kotlin/BuildFiles.kt`. `gokt add app|lib` (both): after the edits are checked, the `go` line of `go.work` becomes the newest `go` directive of every module it uses (the new project, the moved root under `--move-root`, the others), baseline 1.26; a new `go.work` takes it, an existing one is raised and the output says `go.work: use ./x, go 1.26.3 (the newest go line of its modules; it was 1.26.0)`. A refused edit still writes nothing; a second add with the same modules leaves the line.
- Deviations from ticket/spec (+ ADR link): the brief gave `1.27rc1 < 1.27`; Go orders `1.27 < 1.27rc1 < 1.27.0` (checked with `go/version.Compare`), and Go's own check (GK-049) uses that order, so gokt follows Go.
- Findings / open questions added to docs/open-questions.md: Q537 (the `toolchain` line of `go.work` is left alone). New ticket P-191 (a counting `for` loop whose body ends in `return` is rejected by the backend; found writing `goWorkGo` for the launcher).
- Verification: `./gradlew :cli:test --tests '*BuildFilesTest*' --tests '*AddTest*'` green (the ordering table checked against `go/version.Compare` with a Go program: 0 mismatches over 17x17 pairs; `go work lists the newest go line of its modules...`: a root module with `go 1.26.0` gives `go 1.26.0` in the new `go.work` and `go build ./...` in the new module with GOWORK on exits 0, which failed before with `module . listed in go.work file requires go >= 1.26.0`; a later `go 1.26.3` module raises it; refusal with broken markers byte-for-byte unchanged); launcher `AddTest` green; launcherCheck step 3 checks the `go 1.26.0` line after a move, JVM = native.
