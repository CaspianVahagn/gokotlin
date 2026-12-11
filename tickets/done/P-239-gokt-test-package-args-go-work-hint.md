# P-239 · `gokt test -- ./pkg/` narrows the packages; a hint when a parent `go.work` does not list the project (GK-084, GK-093)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | `cli/.../Main.kt` test command (line ~268), `docs/` CLI reference |

## Goal
Go-style package arguments after `--` behave as in `go test`.

## Scope
- in: GK-084: when an argument after `--` is a package pattern (does not start with `-`, and is not the value of a flag that takes one, e.g. `-run X`, `-count 1`), it replaces the default `./...`; with none, `./...` stays. GK-093: when a `go.work` in a parent directory does not `use` the project directory, `gokt build` prints one warning naming the line to add (`go build` from that directory fails otherwise with a confusing `main module ... does not contain package`).
- out: rewriting `go.work`.

## Acceptance criteria
- [ ] CLI test: `gokt test -- -count=1 -race ./gen/a/` runs `go test ... ./gen/a/` only; `gokt test -- -run X` still runs `./...`
- [ ] CLI test: the go.work warning appears for an unlisted nested project and not for a listed one or one without a parent go.work
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Verified by reading `Main.kt:268` (`goArgs + listOf("./...")`).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `cli/src/main/kotlin/gokotlin/cli/GoTestArgs.kt` reads the arguments after `gokt test --` the way `go test` does (`cmd/go/internal/test/testflag.go`): the value flags of `go test` and the build (`-run X`, `-count 1`, `-tags`, `-timeout`, `-bench`, `-o`, ..., also `-test.<name>`) take the next argument, `-x=y` is one argument, `--` / `-args` end the scan, an unknown flag ends the package list, and only one run of packages counts. `Gokt.goTestCommand` (Main.kt) runs `go test [-tags] <args>` when they name a package and `go test [-tags] ./... <args>` otherwise (`./...` first, so it stays a package also before `-args` or after a test-binary flag). `Gokt.goWorkHint` (Main.kt): the `go.work` Go would use in the project (`GOWORK`: `off` none, an absolute path that file, unset / `auto` the nearest one at the project or above) that does not `use` the project gives one warning `gokt: warning: <go.work> does not use this project, ...; add the line "use ./rel/path" ...` on every build (also an up-to-date one); the file is not changed. Docs: `docs/dialect.md` (Running tests; the project search paragraph), `docs/dev-setup.md` (command list).
- Deviations from ticket/spec (+ ADR link): with no package `./...` now comes before the flags (`go test ./... -run X`, was `go test -run X ./...`): the same for flags `go test` knows, and correct after `-args` or a test-binary flag, where the old trailing `./...` was not read as a package. The warning is printed by `Gokt.build`, so `gokt run` / `test` / `debug` / `api-dump` show it too, not only `gokt build`. The help synopsis of `gokt test` in the command tables is unchanged (Q595). No ADR.
- Findings / open questions added to docs/open-questions.md: Q595 (Gradle `goktTest` still appends `./...`; command-table synopsis).
- Verification: `mise exec -- ./gradlew :cli:test --tests 'gokotlin.cli.GoTestArgsTest' --tests 'gokotlin.cli.CliTest.a package after*' --tests 'gokotlin.cli.CliTest.gokt test*'` -> pass (6 tests); the package selection was checked against `go test` 1.26 on a two-package module (`./a -v ./b`, `-count 1 ./a`, `-run -v ./a`, `-run X`, `-args ./a`, `./a -args ./b`). Full gate left to the sentinel.
