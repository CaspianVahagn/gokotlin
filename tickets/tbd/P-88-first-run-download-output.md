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
