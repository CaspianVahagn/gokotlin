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
- [x] `gokt run` in a fixture project prints expected output; invoked from a subdirectory finds go.mod
- [x] Compile error project: diagnostics printed, exit code 1, nothing run
- [x] Project importing `go.fmt`/`go.strings` triggers bind + cache hit on second run (log line)
- [x] Missing go.mod -> clear error
- [x] `./gradlew goldenTest` still passes; `gofmt -l gen` empty
- [x] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Multiple `main` functions: pick `gen/cmd/<main>` from the package declaring `fun main`; if ambiguous, error listing candidates.
- Use the driver API directly (no shelling to Gradle). Go toolchain required on PATH.
- Reuse the golden runner's compile entry point.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->

## Completion note
- Date: 2026-12-02
- Summary: cli module (`cli/build.gradle.kts`, `Main.kt` with the in-process `Gokt.build/run` API, `ProjectLayout.kt`), `installDist` -> `gokt`; `GoBindings` takes a project module (required Go modules bound, cache-hit log line), `BindRunner` runs with GOWORK=off, `Driver.compile`/`IrToGo` take the Go package name; fixtures `tests/cli/{hello,broken}`, `cli/src/test/.../CliTest.kt` (run from a subdirectory, cache miss then hit, compile error exit 1 and no gen/, missing go.mod, two mains). dialect.md section added.
- Deviations from ticket/spec (+ ADR link): one Go package per project instead of one per Kotlin package (Q167; follow-up ticket S8-02); `gen/` is deleted and rewritten on every build; no separate gofmt step (the driver formats; the runner and test check `gofmt -l gen`).
- Findings / open questions added to docs/open-questions.md: Q167 (follow-up: tickets/tbd/S8-02-multi-package-output.md)
- Verification: `./gradlew check :stdlib:checkStdlib`, `:cli:test :cli:installDist`, `./gradlew e2eTest`, `cd rt && gofmt -l . && go vet ./... && go test -race ./...`, `cd bind && go vet ./... && go test ./...`: all green.
