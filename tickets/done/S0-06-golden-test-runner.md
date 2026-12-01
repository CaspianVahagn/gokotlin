# S0-06 · Golden test runner (`goldenTest`)

| Field | Value |
|---|---|
| Stage / WP | S0.5 (plan, without CI per T6) |
| Depends on | S0-05 |
| Route | scout |
| Spec | docs/spec/07-test-harness-and-cli.md#golden-case-flow-gradlew-goldentest |

## Goal
`./gradlew goldenTest` runs every `tests/golden` case through the full flow in the spec and is the POC's quality gate.

## Scope
- in: single-file and directory cases, `.out`/`.go`/`.panic`/`.err`, `-PupdateGolden`, `-Pcase=<name>`, summary table, per-case temp Go module that references local `rt` via `replace`
- out: debug cases (S0-07 adds the Delve stage), e2e cases (S5-10)

## Deliverables
- `tests/runner/src/main/kotlin/gokotlin/tests/{GoldenRunner,Case,GoTool}.kt` (new); Gradle task `goldenTest` in root build
- `tests/README.md` (new): case file suffixes, commands
- remove the temporary JUnit test from S0-05

## Acceptance criteria
- [ ] every arrow of the spec flowchart implemented; one deliberately broken fixture per FAIL kind under `tests/runner/src/test/resources/` proves the runner reports it (gofmt, vet, golden diff, stdout diff, trace, diag)
- [ ] `--update-golden` rewrites `.go` files and nothing else
- [ ] exit code non-zero on any FAIL; SKIP is reported, never counted as PASS
- [ ] cases run in parallel, output deterministic order
- [ ] `./gradlew check` depends on `goldenTest`
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append below, then `git mv` this file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `:tests:runner` has `Case.kt` (discovery of single-file and directory cases, `Status`, `FailKind`), `GoTool.kt` (go/gofmt with `GOWORK=off`, `GOFLAGS=-mod=mod`, `GOTOOLCHAIN=local`), `GoldenRunner.kt` (every arrow of the spec flowchart plus `.skip`; per-case module in `build/golden/<case>` with go.mod and rt `require`+`replace` only when the generated code imports rt; cases run on a thread pool with serialised compilation, results sorted by name; summary table; exit 1 on any FAIL, 2 on unknown `-Pcase`). Gradle task `:tests:runner:goldenTest` (`-Pcase`, `-PupdateGolden`), `check` depends on it. `GoldenRunnerTest` proves each FAIL kind with a broken fixture in `tests/runner/src/test/resources/fixtures` (gofmt and vet fixtures tamper with the generated Go through the `afterCompile` hook because our output is always gofmt-clean/vet-clean), PASS for negative/panic/multi-file cases, SKIP, ordering and `-PupdateGolden` touching only `.go`. `tests/golden/hello.go` and `fib.go` generated and reviewed (hand-written style, Kotlin names kept). `tests/README.md` added.
- Deviations from ticket/spec (+ ADR link): `-PupdateGolden` also creates missing `.go` files; positive `file.kt:line` trace check only after S0-07; no `.race` (Q31). Fixtures live in `tests/runner/src/test/resources/fixtures` (not `.../resources/` root) .
- Findings / open questions added to docs/open-questions.md: Q31
- Verification: `./gradlew goldenTest`, `-Pcase=fib`, `-PupdateGolden`, `:tests:runner:test` (13 tests), `./gradlew check`, `./gradlew build` all green.
