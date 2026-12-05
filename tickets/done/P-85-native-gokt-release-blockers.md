# P-85 · Native gokt works from the published release: manifest jar on JitPack, no checkout path in gokt-jvm

| Field | Value |
|---|---|
| Stage / WP | post-POC (release v0.2.0-alpha.4) |
| Depends on | P-51 |
| Route | scout |
| Spec | docs/adr/0033-native-gokt-launcher.md (amendment P-85), docs/release.md |

## Goal
`gokt build/run/test` of the native launcher and `gokt-jvm` of the release zip work on a machine that has only the published artifacts (found by the v0.2.0-alpha.3 smoke test).

## Scope
- in: publish the classpath manifest as `cli-<v>-classpath.jar` (entry `classpath.txt`), launcher downloads and unpacks it; `launcher-mirror`, `check-launcher.sh`, `release-dry-run.sh` use the jar; `jitpack-prewarm.sh` fails when the jar is not served; no `-Dgokt.bindDir` in the start script, `gokt-jvm` finds `bind` itself (`BindSetup`).
- out: the `bind cache` log noise (P-87); Maven Central (S8-16).

## Deliverables
- `build.gradle.kts` – `:cli:classpathManifestJar`, published with classifier `classpath`
- `launcher/src/main/kotlin/Toolchain.kt` – `fetchManifest`
- `cli/src/main/kotlin/gokotlin/cli/BindSetup.kt` (new), `Main.kt`, `cli/build.gradle.kts`
- `scripts/launcher-mirror.go`, `scripts/check-launcher.sh`, `scripts/release-dry-run.sh`, `scripts/jitpack-prewarm.sh`

## Acceptance criteria
- [ ] `./gradlew launcherCheck` and `./gradlew releaseDryRun` green with the jar manifest
- [ ] `:cli:test` green incl. `BindSetupTest`; the installed `gokt-jvm` start script contains no absolute path
- [ ] after the alpha.4 release: native `gokt run` in a fresh Go-only container and `gokt-jvm run` from the release zip both print the program output
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-05
- Summary: `:cli:classpathManifestJar` publishes the manifest as `cli-<v>-classpath.jar` (entry `classpath.txt`, reproducible jar); the launcher's `fetchManifest` downloads and unpacks it (`extractZip`); `launcher-mirror` reads the manifest from the jar and serves the jar, `check-launcher.sh` and `release-dry-run.sh` use it; `jitpack-prewarm.sh` fails when JitPack does not serve it. `cli/build.gradle.kts` no longer bakes `-Dgokt.bindDir`; `BindSetup` (called from `main` only) uses the checkout's `bind/` when the distribution is `<checkout>/cli/build/install/gokt`, else `go install bind@<version>` into `$GOKT_HOME/bind/<version>/bin` (shared with the launcher). Version 0.2.0-alpha.4, `gokt/` regenerated, interop fixture regenerated.
- Deviations: none; ADR-0033 amended (P-85 section). Docs: `docs/release.md`, `docs/dialect.md`.
- Findings: P-87 (bind cache log noise) created.
- Verification: `./gradlew :cli:test launcherCheck :tests:runner:interopTest` green (launcher check 5/5 incl. compiler download from the mirror via the jar, interop 9/9); `./gradlew releaseDryRun` OK; installed `gokt-jvm` script has no absolute path; a distribution built as v0.2.0-alpha.3 runs `gokt-jvm run` in a fresh golang:1.26 container (JDK mounted, no checkout): `go install bind@v0.2.0-alpha.3` into `~/.gokt/bind`, program output printed, second run reuses it. Post-release smoke test of v0.2.0-alpha.4 (2026-12-05, fresh containers, real JitPack / Go proxy / GitHub Release): `go install gokt@v0.2.0-alpha.4` on Go 1.26 and `install.sh` on Go 1.27, native `gokt run` downloads JDK 25, the manifest jar, 13 compiler jars and gokt-bind (74-79 s) and prints the output, second run 8 s, `build` skips, `test`, `doctor` all ok, `clean`; Gradle `goktRun/Test/Build/Stubs` incl. a Go library; `gokt-jvm` of the release zip (no absolute path) runs, tests and builds without a checkout.
