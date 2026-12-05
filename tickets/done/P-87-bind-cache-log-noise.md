# P-87 · `bind cache hit|miss` lines on every build; misses on the second build

| Field | Value |
|---|---|
| Stage / WP | post-POC |
| Depends on | — |
| Route | drone |
| Spec | docs/spec (binding cache, S3) |

## Goal
A normal build prints no per-package `gokt: bind cache …` lines, and an unchanged second build hits the cache for every package.

## Scope
- in: print the lines only with a verbose flag / `GOKT_VERBOSE`; find why the second `./gradlew goktRun` of a fresh `gokt init` project still misses `io`, `iter`, `unicode` (all hit on the third run), and why `strings` is reported twice in one build.
- out: anything else in the binding cache.

## Notes
Seen in the v0.2.0-alpha.3 smoke test (golang:1.26 container, `gokt init demo && ./gradlew goktRun` three times). The goldens and `launcher-sync.sh` filter the lines today (`grep -v '^gokt: bind cache'`).

## Acceptance criteria
- [ ] default output of `gokt run` / `goktRun` has no `bind cache` lines; a verbose switch shows them
- [ ] second unchanged build: every package a cache hit (test)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-05
- Summary: the misses came from the bind cache key, which hashed `go.sum`; the bind's own `go list -mod=mod` writes `go.sum`, so a fresh project got new keys after its first build (`io`, `iter`, `unicode` missed on the second build) and a build with several binding passes logged `strings` twice (a miss, then a hit under the new key). `go.sum` is no longer part of the key (ADR-0036; `go.mod`, the Go version and the `go` environment still are). The `gokt: bind cache hit|miss <package>` lines print only with `GOKT_VERBOSE=1` (one per package per build). The `grep -v '^gokt: bind cache'` filters in `scripts/check-launcher.sh` and `scripts/launcher-sync.sh` are removed; `GokotlinPluginTest` only has its comment updated. `docs/dialect.md` names `GOKT_VERBOSE`.
- Deviations: no `--verbose` / `-v` flag, the environment variable only (Q423). The key change is a spec deviation, decided in ADR-0036; `BindingCacheTest` asserted that a `go.sum` edit misses and now asserts a hit.
- Findings: Q422 (`go list -mod=mod` can rewrite `go.mod` too; still in the key).
- Verification: before the fix, a fresh `gokt init` project after `rm go.sum`: run 1 miss `strings`, `io`, `iter`, `unicode`; run 2 miss `strings`, `io`, `iter`, hit `strings`, miss `unicode`. After the fix (same steps, `GOKT_VERBOSE=1`): run 1 miss x4, run 2 hit x4 (each package once), run 3 up to date. `./gradlew :compiler:driver:test --tests gokotlin.driver.BindingCacheTest`: 8/8 pass. `./gradlew :cli:test --tests gokotlin.cli.CliTest`: 31/31 pass (new test: default output has no bind cache line, an unchanged build hits every package once). `./gradlew build --rerun-tasks --continue`: BUILD SUCCESSFUL.
