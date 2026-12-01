# S8-01 · `gokt build` / `gokt run` (lite)

| Field | Value |
|---|---|
| Stage / WP | S8.1 (plan) |
| Depends on | S0-06, S5-03, S5-04 |
| Route | drone |
| Spec | docs/spec/07-test-harness-and-cli.md#gokt-build--gokt-run-s8-01-lite, #constraints; docs/spec/06-go-interop.md#flow |

## Goal
A minimal CLI that compiles a Kotlin project inside a Go module and runs it.

## Scope
- in: `gokt build`: find go.mod upward from cwd; sources = `src/main/kotlin/**/*.kt`; Kotlin package `a.b` -> Go package `<module>/gen/a/b`; run bind (cached, S5-03), stub gen (S5-04), compile to `gen/`; exit 1 with diagnostics on failure
- in: `gokt run`: build then `go run ./gen/cmd/<main>`, forwarding stdout/stderr/exit code
- in: `-- args` passthrough; `gen/` header files generated
- out: `gokt init`, `gokt test`, `gokt api-dump`, `gokt.yaml` (project convention only), incremental builds, S6 export

## Deliverables
- `cli/.../Main.kt` (new), `ProjectLayout.kt`, Gradle `installDist` producing `gokt` script
- `tests/cli/` fixture project and test (new)

## Acceptance criteria
- [ ] `gokt run` in a fixture project prints expected output; invoked from a subdirectory finds go.mod
- [ ] Compile error project: diagnostics printed, exit code 1, nothing run
- [ ] Project importing `go.fmt`/`go.strings` triggers bind + cache hit on second run (log line)
- [ ] Missing go.mod -> clear error
- [ ] `./gradlew goldenTest` still passes; `gofmt -l gen` empty
- [ ] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Multiple `main` functions: pick `gen/cmd/<main>` from the package declaring `fun main`; if ambiguous, error listing candidates.
- Use the driver API directly (no shelling to Gradle). Go toolchain required on PATH.
- Reuse the golden runner's compile entry point.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
