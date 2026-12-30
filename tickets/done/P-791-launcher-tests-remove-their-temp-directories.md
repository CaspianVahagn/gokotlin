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
- [x] With `TMPDIR` set to an empty directory, `./gradlew launcherCheck` passes and the directory holds no `gokt-launcher-test-*` afterwards
- [x] The same after a failing test, or its directory is kept on purpose and the test output names it
- [x] Directories with read-only files (a Go module cache) are removed too
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- First choice: Go's `t.TempDir()`, if a gokt test can reach its `testing.T`; else one parent directory per test program that is removed at its end.
- A program that a test has started and that still runs must not write into a removed directory.

## Completion note

- Date: 2026-12-30
- Summary: `tempDir()` records what it makes; `open class TempDirTest` (`launcher/src/test/kotlin/TestSupport.kt`) removes it in an `@AfterTest` hook, so after a failed test too, and gives the owner the rights on read-only directories first. The 22 test classes that use `tempDir()` extend it. `scripts/check-launcher.sh` runs the launcher tests with their own `TMPDIR` and fails when a `gokt-launcher-test-*` is left (a class that does not extend it). `t.tempDir()` was not taken: each of the 166 calls would need the `t` of its test.
- Single leftovers, not changed: `gokt-aot-sample-*` is the training build of the start-up cache (`cli/.../AotCache.kt`, product code, not a test) and `gokt-plugin-test*` is the shared directory of `GokotlinPluginTest`. Both remove it already (`finally`, `@AfterAll`); a directory stays only when the JVM is stopped before that (the two found on 2026-12-30 are a build and a plugin copy that were not finished), which the same code cannot prevent. Both delete with `File.deleteRecursively`, which leaves what is read-only.
- Deviations: a test binary that dies as a whole (a panic in another goroutine, `go test`'s timeout) runs no hook; in `launcherCheck` the directories are then below the script's work directory, which the script removes.
- Verification: `gokt test` in `launcher/` with `TMPDIR` set to an empty directory: ok, 0 entries left; with an added failing test that left a read-only tree: the test failed, 0 left (the added test removed again). `TMPDIR=<empty> ./gradlew launcherCheck`: successful, the directory empty; `gokt/` unchanged.
