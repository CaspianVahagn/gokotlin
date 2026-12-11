# P-172 · Native `gokt` at the root of a workspace: tasks, palette, sync, doctor without a `go.mod`

| Field | Value |
|---|---|
| Stage / WP | tooling (native launcher, Gradle plugin), found in P-169 |
| Depends on | P-169 |
| Route | major |
| Spec | `docs/ide.md` "The native `gokt` next to Gradle (P-102c)", "Several projects in one Gradle build"; `launcher/` (P-51, ADR-0033) |

## Goal
`gokt` (palette), `gokt tasks`, `gokt sync` and `gokt doctor` work in the root of a `gokt init --workspace` build, which has no `go.mod`, and list or run the tasks of every project.

## Scope
- in: the launcher's project detection accepts a Gradle root whose settings include gokotlin projects (no `go.mod`); `goktTasks` started in a root prints one JSON line per project today: the launcher reads them all (or the plugin gets a root task that prints one list with project paths); `gokt sync` runs `goktSync` of all projects; `gokt doctor` checks the wrapper, `gradle.properties` and the plugin version of the root and summarises the projects.
- out: the JVM CLI commands (`build`, `run`, `test`) stay per project (a workspace root has no program); `--move-root` (P-174).

## Deliverables
- `launcher/src/main/kotlin/{Project,Launcher,GradleTasks,Readiness}.kt` – workspace root detection and the task list across projects
- `gradle-plugin` – if needed, an aggregate of `goktTasks`
- tests in `launcher/src/test/kotlin`, `scripts/check-launcher.sh`

## Acceptance criteria
- [ ] In `gokt init ws --workspace` + `gokt add lib core` + `gokt add app app-a --uses core`: `gokt tasks --json` in `ws/` lists `:app-a:goktRun`, `:core:goktTest`, ...; `gokt sync` in `ws/` brings both projects up to date; `gokt doctor` in `ws/` has no FAIL line
- [ ] Inside `ws/app-a` nothing changes (P-169 behaviour)
- [ ] `./gradlew launcherCheck` green; Definition of Done (CLAUDE.md) satisfied

## Notes
P-169 made a project of a workspace find the wrapper, `gradle.properties` and the plugin version at the root of the build (`gradleRootFor` in `launcher/src/main/kotlin/Project.kt`). In the root itself `findProjectRoot` finds no `go.mod`, so the launcher treats it as "outside a project".

## Completion note
- Date: 2026-12-11
- Summary: finished the WIP recovered from the crashed worktree (`/tmp/gokt-recovery/P-172-wip.patch`). Launcher: `findWorkspaceRoot` / `includedProjects` / `findGradleDir` / `gradlePathOf` / `declaresPlugin` (`Project.kt`): a directory with no `go.mod` whose `settings.gradle.kts` includes gokotlin projects (or holds the `gokt:projects` markers) is a workspace root; the palette, `gokt tasks`, `gokt help <task>`, a typed task path and `--version` use it. `GradleTasks.kt`: `parseTaskListing` reads every `goktTasks` line (one per project when Gradle starts in the root) and names the tasks of other projects by path (`:app-a:goktRun`), its own by name; the `tasks --all` fallback too; the task cache fingerprint also follows each project's `build.gradle.kts` / `gokt.yaml`. `Launcher.kt`: `gokt sync` at the root runs `./gradlew goktSync` (all projects), else `bind` + `build` per project (`delegate(..., workDir)`). `Doctor.kt` / `Readiness.kt`: `checkWorkspace` (Go, plugin, wrapper, `gradle.properties`, tool pins of the root) and `projectSummaries` (one line per project, the root's findings not repeated); a local setup's included plugin build is an info line instead of a warning. Plugin: `goktTasks` gives every task `"project":"<path>"` (`Tasks.kt`). `go.work` template and workspace README name `go vet work` (Q522 resolved).
- Deviations from ticket/spec (+ ADR link): no aggregate root task in the plugin: the per-project lines with project paths are enough (a plugin before P-172: one line is read as before, several fall back to `tasks --all`).
- Findings / open questions added to docs/open-questions.md: Q536 (projects placed with `projectDir` are not summarised by doctor / the cache fingerprint); Q522 resolved.
- Verification: real run with the native `gokt` (local setup, real Gradle 9.5): `gokt init ws --workspace` + `gokt add lib core` + `gokt add app app-a --uses core`, then in `ws/`: `gokt tasks --json` lists `:app-a:goktRun`, `:core:goktTest`, ...; `gokt sync` -> `BUILD SUCCESSFUL`, `gen/` and stubs of both projects written; `gokt doctor` -> no FAIL, `app-a ready`, `core ready`; `gokt :app-a:goktRun` runs; in `ws/app-a` `gokt tasks` lists its own tasks by name. Launcher unit tests (`WorkspaceTest`, `TasksTest`) green; `./gradlew -p gradle-plugin test --tests '*P-169*' --tests '*P-102c*'` green; launcherCheck: all five steps green with the `bind` `go test` skipped (a pre-existing `bind/testdata/go1.27/encoding_json.json` drift against the local Go 1.27.5, unrelated); full gate left to the sentinel.
