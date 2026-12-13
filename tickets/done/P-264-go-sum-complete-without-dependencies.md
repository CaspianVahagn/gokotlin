# P-264 · `gokt build` of a project without dependencies leaves `go.sum` without the `rt` module hash: plain `go build` fails (GK-099)

| Field | Value |
|---|---|
| Stage / WP | genki findings v0.6.2 / v0.7.0 (2026-12-12) |
| Depends on | — |
| Route | scout |
| Spec | ADR-0045 amendment P-179 (`go.mod` and `go.sum` complete for a plain `go build`); `launcher/src/main/kotlin/NativeBuild.kt` (~line 190), `Resolve.kt` `completeGoMod`; genki `docs/gokotlin-findings.md` GK-099 |

> Verified 2026-12-13: reproduced on v0.7.0-alpha in a scratch project; any project whose go.sum is regenerated; cause: the completion runs only with library dependencies (`launcher/src/main/kotlin/NativeBuild.kt:190`).

## Goal
After `gokt build`, `go build ./gen/cmd/<program>` works for every project, as it does after `gokt run`.

## Scope
- in: the P-179 completion (`go list -mod=mod -deps ./gen/...`) runs only when `project.libraries` is not empty (`NativeBuild.kt`); a plain project whose `go.sum` lacks the `rt` module hash (only the `/go.mod h1:` line, e.g. after `rm go.sum`) stays incomplete. Run the completion for every project when `go.sum` lacks a module hash of a package that `gen/` imports, or always (measure the cost on hello and genki: one `go list` is ~0.1-1 s, Q635), and keep a no-op build without a `go` process; the same rule for `gokt test` builds.
- out: `go mod tidy`; the stand-alone JVM path (`gokt-jvm` without native `gokt`) only if it still writes builds itself.

## Acceptance criteria
- [x] launcher test: `gokt init`, `rm go.sum`, `gokt build --no-cache`, then `go build ./gen/cmd/<program>` succeeds (offline with the module in the Go module cache)
- [x] the message "go.mod now lists the indirect requirements …" is not printed when only `go.sum` changed (or is worded for that case)
- [x] no extra `go` process on a build with nothing to do; the cost on a normal build measured and in the completion note
- [x] ADR-0045 P-179 amendment extended; `docs/dialect.md` (project layout) if wording changes; `launcherSync`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-13
- Summary: `NativeBuild.kt` runs `completeGoMod` also for a project without libraries when the new `goSumLacksModules` (`Resolve.kt`) finds that `go.sum` has no module hash line (`h1:` without `/go.mod`) for a direct, not replaced requirement of `go.mod`. The `go.mod now lists ...` note appears only when `go.mod` changed; a `go.sum`-only change prints `go.sum now lists the checksums of the Go modules of the generated packages`. The step stays before the build digest is recorded; `gokt test` builds share the code path. Test: `launcher/src/test/kotlin/GoSumCompletionTest.kt` (the trigger table; `gokt init` scaffold without go.sum, `completeGoMod` with `GOPROXY=off`, then `go build -mod=readonly ./gen/cmd/demo` succeeds).
- Cost measured: the trigger reads go.mod and go.sum only. One `go list -mod=mod -deps ./gen/...` on the hello scaffold, warm: 0.020 to 0.023 s (3 runs); the whole `gokt build --no-cache` after `rm go.sum` offline 1.4 s with a warm compiler; a build with nothing to do 8 ms and no `go` process (it ends before the step). "Always" would add the process to every compile; the trigger was chosen for that reason.
- Deviations: none. ADR-0045 P-179 amendment extended, `docs/dialect.md` (dependencies paragraph) worded; `launcherSync` run, `gokt/NativeBuild.go`, `gokt/Resolve.go` regenerated.
- Findings / open questions: none. Manual repro in /tmp: `gokt init`, no go.sum, `GOPROXY=off gokt --plain build --no-cache` -> go.sum has the rt hash, `go build ./gen/cmd/*` ok.
- Verification: `mise exec -- ./gradlew launcherSync` -> pass; `mise exec -- ./gradlew launcherCheck` -> pass (includes the launcher tests).
