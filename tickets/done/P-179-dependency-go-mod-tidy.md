# P-179 · A program with `dependencies:` gets a complete `go.mod`/`go.sum` (GK-041)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-041"; `cli/.../Dependencies.kt`, ADR-0045 |

## Goal
After `gokt build`, `go build ./gen/cmd/<program>` works without a manual `go mod tidy`.

## Scope
- in: when gokt adds the dependency's requires, also write indirect requires and `go.sum` (`go mod tidy` or `go get` of the added modules)
- in: offline behaviour and its error message documented

## Acceptance criteria
- [x] e2e or CLI test: an app with `dependencies: - path: ..` whose library requires a third-party Go module builds with `go build` right after `gokt build`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-041. Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10 (recovered and finished 2026-12-11 after the crash of 2026-12-10)
- Reproduction: DOC-04's `github.com/google/uuid` has no requirements of its own, so nothing was missing. With a library that imports `charm.land/lipgloss/v2` (15 indirect modules) the app's `go build ./gen/cmd/app` right after `gokt build` failed with `go: updates to go.mod needed; to update it: go mod tidy`: gokt had added `charm.land/lipgloss/v2` (`go mod edit -require`), the binder's `go list -mod=mod` had added the 4 modules of the bound API, 11 indirect requirements were missing. `go.sum` was not the problem in that run (the binder loads every package of the closure), but it is with an empty `go.sum` too (checked).
- Summary: `Dependencies.completeGoMod` (`cli/.../Dependencies.kt`), called by `Gokt.build` (`Main.kt`) after a successful compile of a project with libraries: `go list -mod=mod -deps -f '{{if false}}{{end}}' [-test] [-tags=...] ./gen/...` in the project, the go command's own completion for the packages gokt generated: it writes the missing `// indirect` requirements and `go.sum` lines and nothing when both are complete (`gokt: go.mod now lists the indirect requirements of the dependencies' Go modules (go.sum completed too)` only when `go.mod` changed). It runs before the build digest is recorded, so the next build is skipped. Offline (`GOPROXY=off`, `GOFLAGS=-mod=mod`) it works from the Go module cache; a module that cannot be had is a warning that names the go error and says what to do (`gokt: warning: go.mod and go.sum could not be completed ... (offline: the modules must be in the Go module cache; run go mod tidy or the build again when the Go proxy can be reached)`), exit 0 (gen/ is complete), and the digest is not stored, so the next `gokt build` tries again. The Gradle plugin runs the same `build` command (warm compiler or its own JVM, `Cli.execute` -> `Gokt.build`), and the native `gokt` delegates `build` to the JVM (`launcher/.../Launcher.kt`, `jvmCommands`), so all three behave the same. Tests (`DependenciesTest`): a path library whose Go module `example.com/mid` (file proxy) imports `example.com/leaf`: after `gokt build`, `go build -o` of the program and `go vet ./gen/...` with `-mod=readonly` and `GOPROXY=off` pass, the binary prints `HI!`, `leaf` is `// indirect` in go.mod and both are in go.sum, the next build is skipped and a `--no-cache` build writes nothing (the test fails without the fix: `leaf` missing); `completeGoMod` alone: a build without tests does not add a module only a `_test.go` file imports, a test build does and `go test` passes, a second run writes nothing; offline with an empty module cache it returns the warning with the `GOPROXY=off` hint, without `gen/` it does nothing.
- Deviations from ticket/spec (+ ADR link): `go list -deps` instead of `go mod tidy` / `go get` (reasons in the ADR-0045 amendment "Amended in P-179"). The completion runs only for projects with `dependencies:` (Q525). Known cost: when the completion changes `go.mod`, the project's own bind cache keys (over `go.mod`) miss once on the next real build; P-183's shared layer turns those misses into hits.
- Findings / open questions added to docs/open-questions.md: Q525 (projects without libraries are not completed), Q526 (why DOC-04 could not reproduce it).
- Recovery (2026-12-11): applied from the saved worktree patch onto master after P-178 (dialect.md paragraph merged with P-178's). Checked: the completion runs with `GOWORK=off` and an explicit `-mod=mod` (`GoModDownload.run`), so it behaves the same in the e2e runner and TestKit (both `GOPROXY=off`); the e2e libraries and the TestKit library projects import only `rt` (local `replace`), so it completes nothing there and writes no file below `tests/e2e`; the warning path returns exit 0 (`Gokt.build`), so neither the CLI nor the Gradle task fails on it. The new CLI test was confirmed to fail with the completion switched off (`leaf` missing from go.mod). Docs site: `start/libraries` (what happens in the build) and `reference/agents.md` (dependencies paragraph); the open questions numbered Q525, Q526.
- Verification (2026-12-11, targeted per owner instruction; the sentinel runs the full gate): `./gradlew :cli:test --tests 'gokotlin.cli.DependenciesTest'` 32 tests PASS; `./gradlew e2eTest -Pcase=library_dependency`, `-Pcase=library_dependency_tests`, `-Pcase=library_embed` PASS (offline, `GOPROXY=off`), `git status tests/e2e` clean afterwards.
