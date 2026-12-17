# P-376 · `GoSumCompletionTest` depends on `rt v0.7.0-alpha` being in the machine's Go module cache: serve rt from a local proxy

| Field | Value |
|---|---|
| Stage / WP | post-POC (launcher tests, P-264 follow-up) |
| Depends on | P-264 |
| Route | scout |
| Spec | `docs/release.md` (the native launcher, `launcherCheck`), `scripts/release-dry-run.sh` (`goproxy-pack.go`) |

## Goal
The launcher test `go_sum without rt is completed and then a plain go build works` runs offline on any machine and through a version bump, without a released `rt` in the Go module cache.

## Scope
- in: `launcher/src/test/kotlin/GoSumCompletionTest.kt` (the scaffold pinned to `v0.7.0-alpha`, `GOPROXY=off`); a `file://` Go proxy built from the checkout's `rt` with a fixed fake version (reuse `scripts/goproxy-pack.go` of the dry run, or pack it in the test/`check-launcher.sh`), with `GOPROXY=file://...`, a temporary `GOMODCACHE`, `GOSUMDB=off`, `GOFLAGS=-mod=mod` as needed, so the completion really fetches from the proxy.
- out: the string-only version fixtures of `ToolchainTest`, `NativeCommandsTest`, `ReadinessTest` (no module needed); pinning the test to `GOKT_VERSION` (fails in the release window of `docs/release.md` step 3, before the `rt/` tag exists).

## Acceptance criteria
- [x] the test passes with an empty Go module cache (`GOMODCACHE=$(mktemp -d)`) and no network.
- [x] no released gokotlin version is named in the test; it does not read the user's module cache.
- [x] `./gradlew launcherCheck` green.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Found 2026-12-17 in the P-363..P-373 batch gate: `launcherCheck` failed with `module lookup disabled by GOPROXY=off` because the cache held only a `.lock` for `rt@v0.7.0-alpha` (cache cleaned since P-264, 2026-12-13); `go mod download ...rt@v0.7.0-alpha` made it green again. The launcher itself is current (`Build.kt` `GOKT_VERSION = v0.11.0-alpha`).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-17
- Summary: the test packs `rt` of the checkout itself (`go run scripts/goproxy-pack.go <repo> <tmp>/proxy v0.0.0-test.1 rt`, repo found with `findUp("scripts/goproxy-pack.go")`), scaffolds the project at that fake version and runs the completion and the build with `GOPROXY=file://<tmp>/proxy`, a fresh `GOMODCACHE`, `GOSUMDB=off`; all five variables are restored afterwards. Packing inside the test (not in `check-launcher.sh`) keeps `gokt test` in `launcher/` runnable standalone with no env contract; the cost is one `go run` of a small packer. No released version string is named, the user's module cache is not read.
- Deviations from ticket/spec (+ ADR link): none. `check-launcher.sh` and `goproxy-pack.go` unchanged; `launcher/src/main` unchanged, so `gokt/` needs no regeneration (launcherCheck confirms).
- Findings / open questions added to docs/open-questions.md: none. Other tests: `BinderTest` already builds its own file:// proxy / local replaces; the version fixtures of `ToolchainTest`, `NativeCommandsTest`, `ReadinessTest` are string-only.
- Verification: `mise exec -- ./gradlew launcherCheck` -> check-launcher: OK. `gokt-jvm test` in launcher/ with `GOPROXY=off` in the environment -> ok (the test sets its own proxy and an empty module cache).
- Review fix (2026-12-17): proxy and module cache in one scratch dir, `GOFLAGS=-modcacherw`, `removeAll(scratch)` in `finally` (an uncached run left no module cache in /tmp); the general leak of launcher test temp dirs is Q883. Sentinel: `gokt-jvm test` in `launcher/` with `GOFLAGS=-count=1` ok.
