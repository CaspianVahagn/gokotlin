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
