# P-89 · `go install` of gokt / gokt-bind downloads the whole repository as a module

| Field | Value |
|---|---|
| Stage / WP | post-POC (release layout) |
| Depends on | P-51 |
| Route | research -> scout |
| Spec | docs/release.md, ADR-0028 (JitPack), ADR-0033 |

## Goal
Installing `gokt` or `gokt-bind` fetches only the `gokt`, `bind` and `rt` modules.

## Scope
- in: the release tag `vX.Y.Z` (needed by JitPack) sits on the repository root, so the Go proxy also serves `github.com/CaspianVahagn/gokotlin@vX.Y.Z` (a module without `go.mod`). `go install github.com/CaspianVahagn/gokotlin/gokt@vX.Y.Z` checks every path prefix and downloads that root zip: 2.3 MB, against 95 KB (gokt), 183 KB (bind), 122 KB (rt) for v0.2.0-alpha.4. It also shows as `go: downloading github.com/CaspianVahagn/gokotlin v0.2.0-alpha.4` in every first build. Research the options (a JitPack tag name that is not semver for Go, e.g. `release-X.Y.Z` with JitPack's version mapping; a root `go.mod` that keeps the zip small; anything the plugin's version pinning then needs) and decide in an ADR.
- in: the `go: downloading ...` lines of `go install` inside `gokt` (7 on the first build): print them only on failure or verbose.
- out: Maven Central (S8-16).

## Acceptance criteria
- [ ] ADR with the chosen tag scheme; `docs/release.md` and the scripts follow it
- [ ] fresh container: `go install …/gokt@<new tag>` and the first `gokt run` do not download the repository root (GOFLAGS=-x or the proxy log shows it)
- [ ] the first `gokt run` shows no `go: downloading` lines unless it fails

## Completion note (partial, 2026-12-05)
- Summary: **Research and ADR**: [ADR-0037](../../docs/adr/0037-release-tag-scheme-go-root-module.md) (Status **Proposed**, owner decides). Experiments with a local Go proxy (Go 1.27.2): a root `go.mod`, a root `go.mod` with another module path and `retract` all still make `go install …/gokt@v` download the root zip; only a root without a `vX.Y.Z` version does not. Recommendation: JitPack tag `X.Y.Z` (no `v`), Go tags unchanged. Not implemented in the scripts: it splits the Maven and the Go version in about fifteen files and changes the coordinates users type, so it is the follow-up ticket P-95 (after the owner decides). **Quiet `go install`**: `launcher/src/main/kotlin/Delegate.kt` (`ensureBind`) and `cli/.../BindSetup.kt` capture the output of `go install` and print it only on failure or `GOKT_VERBOSE=1`; the JVM CLI's `run` and `test` run a quiet `go mod download` first (`Main.fetchModules`), so the first `go run` prints no `go: downloading` lines (checked with a local proxy: `go mod download` is silent, writes `go.sum` under `-mod=mod`, and the following `go run` prints nothing). `gokt/` regenerated (`launcherSync`).
- Deviations: tag scheme not implemented (see above); docs/release.md only notes ADR-0037 and the quiet output.
- Findings: Q427, Q428.
- Open: ADR-0037 decision; acceptance 1 (ADR with the chosen scheme, scripts follow) after it; acceptance 2 (fresh container, `GOFLAGS=-x`) at the first release after P-95, the mechanism is proven locally; acceptance 3 met for the launcher and JVM CLI paths (see verification).

## Completion note (2026-12-19)
- Summary: closed by P-95 (ADR-0037 accepted 2026-12-18, implemented, released as `0.13.0-alpha`). The partial note above covers the quiet `go install` / `go mod download`.
- Verification of the remaining criteria: fresh `golang:1.26` container, `GOFLAGS=-x go install github.com/CaspianVahagn/gokotlin/gokt@v0.13.0-alpha`: the root is probed (`.info` 404) and no root zip is fetched; the module cache holds `gokt` and `rt` only (`tickets/done/P-95-*.md`, "Release check"). ADR-0037, `docs/release.md` and `scripts/` follow the scheme (P-95).
- Deviations: none beyond the split into P-95.
