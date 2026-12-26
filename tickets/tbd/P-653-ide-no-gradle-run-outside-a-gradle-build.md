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
- [ ] Test: a sync request for a gokotlin directory outside every Gradle build starts no external-system task; one inside a build still does
- [ ] `./gradlew -p intellij-plugin test` green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Check first whether it reproduces (the test above, run before the change).
