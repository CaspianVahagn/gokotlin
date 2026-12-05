# P-88 · First build prints 15 download lines with full URLs

| Field | Value |
|---|---|
| Stage / WP | post-POC (UX of the native launcher) |
| Depends on | P-51 |
| Route | drone |
| Spec | docs/adr/0033-native-gokt-launcher.md |

## Goal
The first `gokt build/run` reports the toolchain download in a few lines instead of one line per file.

## Scope
- in: `launcher/src/main/kotlin/Http.kt` / `Toolchain.kt` messages: today `gokt: downloading <jar> (<full URL>)` once per jar (13 jars + manifest + JDK = 15 lines, smoke test of v0.2.0-alpha.4). Print one line per phase ("downloading JDK 25 (190 MB)", "fetching the compiler v…: 13 jars, 60 MB"), a summary when done; full URLs only with a verbose switch (`GOKT_VERBOSE=1`, shared with P-87) and in error messages.
- out: a progress bar (not needed for a one-time download).

## Acceptance criteria
- [ ] first `gokt run` of a fresh project prints at most 4 `gokt:` lines before the program output
- [ ] a failed download still names the URL and the HTTP status
- [ ] `launcherCheck` step 5 adjusted; Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-05
- Summary: the per-file line `downloading <what> (<url>)` is printed only with `GOKT_VERBOSE=1` (`verboseOutput()` in `launcher/src/main/kotlin/Main.kt`). The default output of a first run is one line per phase: `downloading Temurin JDK 25`, `fetching the compiler <v>: N jars`, and the summary `compiler <v> ready: N jars, <size>` (the jars' sizes are summed per slot, no shared counter). `unpacking the JDK` is verbose only. A failed body copy now names the URL too; HTTP status errors were already `cannot download <url>: HTTP <status>`. `gokt/` regenerated (`launcherSync`), `scripts/check-launcher.sh` step 5 asserts at most 4 `gokt:` lines and no URL in the default output of the first build, and the launcher unit test counts the 15 scaffold files (P-90).
- Deviations: the summary line of the JDK with its size is dropped, so that a first run prints 4 `gokt:` lines (JDK start, compiler start, compiler ready, gokt-bind install); the size of the JDK is unknown before the download (Q424).
- Findings: Q424.
- Verification: `./gradlew launcherSync` regenerated `gokt/`; `./gradlew launcherCheck` OK (step 5: downloaded 14 files from the mirror once, the second run downloads nothing, the default first build prints at most 4 `gokt:` lines and no URL); `gofmt -l gokt/` empty; launcher unit tests pass (`InitCleanTest` now expects 15 files).
