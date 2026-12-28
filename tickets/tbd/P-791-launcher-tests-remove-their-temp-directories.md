# P-791 · The launcher tests remove their temporary directories

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/spec/00-decisions.md (P-51, ADR-0033: the launcher) |

## Goal
A run of the launcher tests leaves nothing in the temporary directory of the machine.

## Scope
- in: `tempDir()` in `launcher/src/test/kotlin/TestSupport.kt` calls `mkdirTemp("", "gokt-launcher-test-")` and nothing removes the directory. On 2026-12-28 there were 7048 of them in `/tmp` (538 MB, which is memory there) and 1840 in `/var/tmp` (146 MB)
- in: single leftovers of other tests, `gokt-aot-sample-*` and `gokt-plugin*` in `/tmp`: find what makes them, and remove them the same way or say here why not
- out: folders that exist already (the owner deletes them)

## Deliverables
- `launcher/src/test/kotlin/TestSupport.kt` – directories that are removed at the end of the test or of the test program
- `gokt/` – only if `launcherSync` changes it

## Acceptance criteria
- [ ] With `TMPDIR` set to an empty directory, `./gradlew launcherCheck` passes and the directory holds no `gokt-launcher-test-*` afterwards
- [ ] The same after a failing test, or its directory is kept on purpose and the test output names it
- [ ] Directories with read-only files (a Go module cache) are removed too
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- First choice: Go's `t.TempDir()`, if a gokotlin test can reach its `testing.T`; else one parent directory per test program that is removed at its end.
- A program that a test has started and that still runs must not write into a removed directory.
