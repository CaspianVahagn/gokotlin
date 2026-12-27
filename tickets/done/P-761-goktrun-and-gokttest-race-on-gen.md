# P-761 · **Silently wrong.** `./gradlew goktRun goktTest` in one call: the tests may not run, and the build is green

| Field | Value |
|---|---|
| Stage / WP | S8 (Gradle plugin), 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/adr/0026-*, docs/ide.md |

## Goal
Tasks of one project that write or read the same `gen/` never overlap, in any combination and order of tasks in one Gradle call.

## Evidence
Found by the docs check of 2026-12-27 in a workspace (configuration cache on, as `gokt init` sets it). `goktRun` rebuilds `gen/` without tests while `goktTest` uses it.

```
gokt init ws --workspace --local-rt <tree>/rt
cd ws; gokt add lib core; gokt add app api --uses core; gokt add app tool
rm -rf */gen; ./gradlew goktRun goktTest --continue      # several times
```

Expected `ok .../api/gen/cmd/api` every time. In 2 of 6 runs `? example.com/gws/api/gen/cmd/api [no test files]` with `BUILD SUCCESSFUL`; once `open gen/cmd/api/MainTest_test.go: no such file or directory`, `BUILD FAILED`. `goktTest` alone is right; a single project passed 6 of 6, which proves nothing. Not known whether 0.20.0-alpha does the same.

## Scope
- in: all tasks of the plugin that share `gen/` (`goktBuild`, `goktRun`, `goktTest`, `goktSync`, `goktExport`, ...), also of a project that others use as a library; the configuration cache and `--parallel`; the same question for two `gokt` commands started beside each other (at least: say what happens)
- in: a `goktTest` that finds no test files although the project has test sources is an error, not a green build
- out: speed

## Acceptance criteria
- [x] TestKit test that fails without the fix; the repro above 10 of 10
- [x] Checked whether 0.20.0-alpha has it (release notes)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-27)

**Cause.** `goktRun` and `goktBuild` run `gokt` without the tests and prune `gen/` of the `_test.go` files; with the configuration cache Gradle runs the tasks of one project side by side.

**0.20.0-alpha has it.** Installed `gokt` 0.20.0-alpha, plugin from JitPack, the workspace of the evidence: 8 runs of `goktRun goktTest`, all `BUILD SUCCESSFUL`, in 7 the tests of `api` or `tool` did not run.

**Fix.** (1) Plugin: a shared build service per project (`GoktProjectOutput`, one `gokt*` task at a time, output snapshot included); `goktRun` / `goktDebug` `mustRunAfter` the other `gokt*` tasks of the project. (2) Native `gokt`: `build/gokt.lock` (`launcher/src/main/kotlin/ProjectLock.kt`) for `build`, `run`, `test`, `debug`, `bind`, `export`, `api-*`, `clean`; released before the program and before Delve. (3) `gokt test` (so `goktTest` too) fails when the project has test sources and `gen/` has no `_test.go`. ADR-0026 amendment.

**Libraries.** A build of `api` writes the code of `core` into `api/gen/core`, never into `core/gen` (the `[no test files]` of `api/gen/core` is right: a library's tests run in the library).

**Verification.** TestKit: the three P-761 tests of `GokotlinPluginTest` (the fake-`gokt` one fails with the service and the ordering removed); `launcher/src/test/kotlin/ProjectLockTest.kt`; `launcherCheck`; `:cli:test`; the whole `gradle-plugin check`; the repro with the tree's plugin 10 of 10.

**Limits.** Q1472. `goktRun goktTest` now runs the tests first, so a failing test stops the program from starting (without `--continue`).

