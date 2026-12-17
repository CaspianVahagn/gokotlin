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
- [ ] the test passes with an empty Go module cache (`GOMODCACHE=$(mktemp -d)`) and no network.
- [ ] no released gokotlin version is named in the test; it does not read the user's module cache.
- [ ] `./gradlew launcherCheck` green.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Found 2026-12-17 in the P-363..P-373 batch gate: `launcherCheck` failed with `module lookup disabled by GOPROXY=off` because the cache held only a `.lock` for `rt@v0.7.0-alpha` (cache cleaned since P-264, 2026-12-13); `go mod download ...rt@v0.7.0-alpha` made it green again. The launcher itself is current (`Build.kt` `GOKT_VERSION = v0.11.0-alpha`).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
