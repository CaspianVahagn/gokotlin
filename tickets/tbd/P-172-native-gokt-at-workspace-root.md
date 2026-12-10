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
