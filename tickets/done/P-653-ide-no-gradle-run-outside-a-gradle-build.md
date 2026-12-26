# P-653 · IntelliJ plugin: no `goktSync` for a directory that no Gradle build holds

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling), 0.21.0-alpha |
| Depends on | P-436, P-464; best done with or before P-465 |
| Route | scout |
| Spec | docs/ide.md, ADR-0067 |

## Goal
The plugin starts Gradle only in directories that belong to a Gradle build.

## Why
Found in the P-465 spike by reading the code, **not reproduced**: `GoktAutoSyncFileListener` / the save listener request a sync for every directory below the project that `GoktModuleSdk.isGoktProjectDir` accepts (`gokt.yaml`, or `go.mod` next to `src/main/kotlin`), such as `.genki/`. `GoktSyncRunner.runAuto` then starts it; `GoktSyncPlan.runDirs` falls back to the directory itself when `rootOf` knows no build. So a changed `.genki/go.mod` runs `goktSync` through Gradle in a directory without a build: it fails in the Build window, and Gradle may leave `.gradle/` in the project.

## Scope
- in: a directory with no Gradle module (no entry in `buildRoots`) is not synced by Gradle; no balloon or build window for it
- out: the refresh of a project without Gradle (P-465)

## Deliverables
- `intellij-plugin/src/main/kotlin/gokotlin/intellij/` (`GoktSyncRunner`), with a test

## Acceptance criteria
- [x] Test: a sync request for a gokotlin directory outside every Gradle build starts no external-system task; one inside a build still does
- [x] `./gradlew -p intellij-plugin test` green
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Check first whether it reproduces (the test above, run before the change).

## Completion note
- Date: 2026-12-26
- Summary: reproduced first (`GoktSyncWithoutBuildTest`, before the change: `runAuto` started `goktSync` in `.genki/`). `GoktSyncPlan.gradleDirs` keeps a directory that an imported module belongs to, or that has a `build.gradle[.kts]` / `settings.gradle[.kts]` of its own; `runAuto` starts nothing for the rest. The run after a Gradle import is unchanged. `GoktSyncRunner.startTask` is the seam the test replaces.
- What Gradle 9.5.0 does there (tried on the command line): without an outer build it fails ("does not contain a Gradle build") and writes nothing; inside one it fails ("is not part of the build") after writing `.gradle/` in the outer root. So the symptom was a failed run per change, nothing written into `.genki/`.
- Deviations from ticket/spec: a directory with a build script of its own that no build includes is still synced, as before.
- Findings: none
- Verification: `./gradlew -p intellij-plugin test`

