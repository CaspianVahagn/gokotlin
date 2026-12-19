# P-420 · `gokt test` / `go ... ./...` must not see the library cache copies (0.14.0 regression)

| Field | Value |
|---|---|
| Stage / WP | bug fix, release 0.14.1-alpha (owner 2026-12-19) |
| Depends on | P-198e, P-198f |
| Route | scout |
| Spec | ADR-0045 (B', P-198e/f library cache); `launcher/src/main/kotlin/Resolve.kt` (`bindCacheDir`, `build/gokt/cache`); `launcher/src/main/kotlin/GoTestArgs.kt` (`./...`) |

## Goal
`gokt test` in a project with a library dependency passes. Found while bumping genki to 0.14.0-alpha: `go test ./...` also compiles `build/gokt/cache/libs/<key>/gen/genki/...`, the cached library output, and fails with `[setup failed] cannot find module providing package gokt-library.invalid/genki/sentinel/auth` (ten packages). The project's own `gen/` packages pass.

## Scope
- in: keep every Go package pattern of the project (`./...` of `gokt test`, `go vet ./...`, `go build ./...`, IDE `go list ./...`) away from the cache, independent of where the cache lives (in the project or below a parent `go.work` dir, `bindCacheDir`). Preferred: a `go.mod` marker in the cache root (`module gokt-cache.invalid`, plus a README line) written when the cache directory is created and on every use if missing (old caches); Go treats a nested module as its own tree, so `./...` stops there. Alternative if the marker breaks anything (the binding cache in the same root, `go mod download` runs there?): name the directory so Go ignores it (`_cache`), with a migration of existing caches. Check the binding cache shares the root and is unaffected.
- Find out why `tests/e2e/library_dependency_tests` did not catch it (does the runner call `go test` with explicit packages, or does the case not use the cache?) and make the e2e cover `gokt test` with `./...` in a project whose library comes from the cache.
- out: other cache behaviour.

## Acceptance criteria
- [ ] e2e case (new or extended `library_dependency_tests`) runs `gokt test` (default `./...`) in a project with a `path:` library after a cached build: passes; failed before the fix (state it)
- [ ] `go vet ./...` and `go build ./...` in that project skip the cache
- [ ] launcher tests; `launcherSync` + `launcherCheck`; CHANGELOG `## Unreleased` `### Fixed` entry (P-420, 0.14.0 regression)
- [ ] Definition of Done (CLAUDE.md) satisfied
