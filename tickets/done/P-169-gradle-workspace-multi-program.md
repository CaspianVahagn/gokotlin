# P-169 · Gradle workspace with several gokotlin projects: `gokt init --workspace`, `gokt add app|lib`

| Field | Value |
|---|---|
| Stage / WP | tooling (CLI, native launcher, Gradle plugin), owner request 2026-12-10 (GK-002) |
| Depends on | P-168 (init templates) |
| Route | major (owner request 2026-12-10, together with P-170) |
| Spec | `docs/dialect.md` `gokt.yaml` block (~line 1864), `gokt init` (~line 1883), dependencies (P-145, ADR-0045); ADR-0026 (Gradle plugin); `docs/ide.md`; `launcher/` (P-51, ADR-0033) |

## Goal
One Gradle build manages several gokotlin projects, each with its own `gokt.yaml` and at most one `fun main` (the rule stays), and gokt sets it up and extends it in one command, editing the `*.kts` files itself.

## Design (owner direction; names may be refined in the completion note)
- `gokt init <dir> --workspace [--module <prefix>]`: the root of a workspace: `settings.gradle.kts` (plugin management as today, the gokotlin plugin version declared once, a marked block for the included projects), root `build.gradle.kts` (`plugins { id("…gokotlin") version "X" apply false }`), Gradle wrapper, `gradle.properties`, `go.work`, `.gitignore`, README. No `gokt.yaml` and no sources at the root.
- `gokt add app <name> [--uses core,util]` / `gokt add lib <name>` (run in the workspace root or any subdirectory): creates `<name>/` with `gokt.yaml` (`program: <name>` for an app; `dependencies: - path: ../core` per `--uses`), `go.mod` (`<prefix>/<name>`), `build.gradle.kts` applying the plugin without a version, `src/main/kotlin` (an app: `Main.kt` with `fun main`; a lib: one public function, no `main`), `src/test/kotlin`; then adds `include("<name>")` to the marked block of `settings.gradle.kts`, `use ./<name>` to `go.work`, and `.run/` configs `goktRun` / `goktDebug` for `:<name>`. Idempotent: an existing name is an error, a second run of the same include does not duplicate it. `gokt add dep <app> <lib>` (or `--uses` on an existing app) adds a dependency line.
- `.kts` edits are textual inside a marker block (`// gokt:projects begin` / `end`); a file without the markers gets them appended once; anything that cannot be edited safely is an error that prints the line to add by hand. No other user content is touched.
- From the root: `./gradlew :app-a:goktRun`, `./gradlew goktBuild` / `goktTest` run every project (Gradle's task selection); `gokt run|build|test` inside a project as today; optional `gokt run --project app-a` from the root.
- `gokt add` in an existing single project is P-170 (next ticket): keep the command and file-editing code reusable for it.
- JVM CLI (`cli/`) and native launcher (`launcher/`, then `./gradlew launcherSync`) do the same (`launcherCheck` compares them); the launcher shows off interop (memory: launcher showcase goal), gaps become tickets.

## Acceptance criteria
- [ ] `gokt init ws --workspace && cd ws && gokt add lib core && gokt add app app-a --uses core && gokt add app app-b --uses core`, then `./gradlew :app-a:goktRun :app-b:goktRun goktTest` and `gokt run` inside each app work (CLI test or TestKit test in `gradle-plugin`, plus a launcher test)
- [ ] re-running `gokt add app app-a` fails cleanly; `settings.gradle.kts` / `go.work` unchanged by a failed or repeated command; user content outside the markers kept
- [ ] the IDE model works per project (`ideStubs` / dependency source roots, `docs/ide.md`)
- [ ] `docs/dialect.md` (`gokt init`, new `gokt add`), docs site `start/` commands page; `./gradlew build launcherCheck` and `./gradlew -p gradle-plugin check` green; Definition of Done (CLAUDE.md) satisfied

## Notes
- Init code: `cli/src/main/kotlin/gokotlin/cli/Cli.kt` (`init`), `CommandTable.kt`, templates `cli/src/main/resources/init/templates/`; launcher `launcher/src/main/kotlin/Init.kt`, `Launcher.kt`, `CommandTable.kt`, templates `launcher/src/main/resources/init/templates/`.
- Check that the Gradle plugin works applied in several subprojects of one build (task names, configuration cache, the shared `build/gokt` paths per project, the `gokt` home / version resolution once per build).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary:
  - `gokt init <dir> --workspace [--module <prefix>]` (`cli/.../Init.kt`, `launcher/src/main/kotlin/Init.kt`): settings (pluginManagement, `dependencyResolutionManagement` repositories for a published setup, the marker block), root `build.gradle.kts` with `id(...) version "vX" apply false` (local: `apply false` from the included plugin build), wrapper, `gradle.properties` (configuration cache + `gokt.modulePrefix`), `go.work` (marker block, no `use` yet), `.gitignore`, README; new templates `*.workspace.*`, `go.work.tmpl`, `README.workspace.md.tmpl`. Single-project output unchanged (the `.run/` templates got `@@RUN@@` / `@@TASK@@`, empty for init).
  - `gokt add app|lib <name>` / `gokt add dep <project> <lib>...` (`cli/.../Add.kt`, `launcher/src/main/kotlin/Add.kt`, command table, `Cli.kt` / `Launcher.kt` dispatch): project files from new templates (`build.gradle.kts.project.tmpl`, `repositories.gradle.kts.tmpl`, `Library.kt.tmpl`, `LibraryTest.kt.tmpl`, the init `Main.kt` / `gokt.yaml` / `.run/`), then the settings and `go.work` edits. Every edit is computed first; any problem prints the line to add by hand plus `gokt: nothing was written`, exit 1.
  - The text editors are pure functions (`cli/.../BuildFiles.kt`, `launcher/src/main/kotlin/BuildFiles.kt`, same messages): marker block (append once, insert before `end` with its indentation, CRLF kept, refuses anything but one begin/end pair), `include` / `use` detection anywhere in the file (also `":x"`, `use ( ... )` blocks, normalized paths), `gokt.yaml` `dependencies:` (append the key, extend a block list after its last item or indented comment, turn `[]` into a block keeping the comment, refuse any other value).
  - Gradle plugin (`gradle-plugin/.../Programs.kt`, `GokotlinPlugin.kt`): `goktRun` / `goktDebug` selected by name skip a library (no `fun main`) and, when Gradle starts in a gokotlin program (its directory, or a root project that is a program), the other programs; they never run two at once (shared `GoktTerminal` build service, `maxParallelUsages = 1`; the configuration cache runs tasks of different projects in parallel otherwise). Checked: per-project `build/gokt` paths, task names `:<name>:goktX`, configuration cache reuse with several projects, one plugin class loader (root `apply false`) so one warm compiler.
  - Launcher: a project of a workspace finds the wrapper, `gradle.properties` and the pinned plugin version at the root of its Gradle build (`gradleRootFor` in `Project.kt`; `pinnedVersion`, readiness checks and fixes, `gradlew` in `Launcher.kt` / `GradleTasks.kt`).
  - Tests: `cli/src/test/.../BuildFilesTest.kt` (table-driven, every case also checked idempotent; refusal leaves the text unchanged), `cli/src/test/.../AddTest.kt` (workspace files, refusals leave a snapshot of every file unchanged, `gokt run` / `gokt test` in the projects), `launcher/src/test/kotlin/AddTest.kt` (same table, workspace flow, refusals, pin / wrapper from the root), TestKit `GokotlinPluginTest` "a workspace of a library and two apps ..." (`:app-a:goktRun :app-b:goktRun goktTest`, `goktRun` by name twice with the configuration cache reused, from `app-b/` only app-b, `-PideProbe` for all three projects with no `e: file:` line), `scripts/check-launcher.sh` step 3 (init `--workspace` variants and a whole add flow with refusals: JVM CLI = native, files and text).
  - Docs: `docs/dialect.md` (`gokt init --workspace`, `gokt add`, `goktRun` selection), `docs/ide.md` ("Several projects in one Gradle build"), docs site `start/commands.md`, `reference/agents.md`, published to `documentation-static/`.
- Deviations from ticket/spec:
  - `program:` is the Go identifier of the name (`app-a` -> `program: app_a`), since `program:` must be a Go identifier (it names `gen/cmd/<program>`).
  - `--uses` on an existing app is not a second spelling of `add dep`: `gokt add app <existing>` is always the clean "exists" error (acceptance 2); `gokt add dep <app> <lib>` adds dependencies. `gokt add lib <name> --uses ...` is refused (exit 2) and `gokt add dep <library> ...` exit 1: `path:` dependencies count only in the built project (ADR-0045).
  - The optional `gokt run --project app-a` from the root is not implemented (`./gradlew :app-a:goktRun` or `gokt run` in `app-a/`); the native palette / `gokt tasks` / `gokt sync` at a workspace root (no `go.mod`) is P-172.
  - `go.work` carries the `use` lines for gopls / `go vet` in the root; gokt and the Gradle tasks keep `GOWORK=off` (unchanged).
- Findings / open questions: Q511 (IntelliJ and a library that is a source root of several modules, pending user verification), Q512 (test-only `go.*` imports get no stub; ticket P-173), Q513 (`onlyIf` runs after the skipped task's dependencies), Q514 (how `gokt add` detects the build's gokotlin setup). New tickets: P-172 (native gokt at a workspace root), P-173 (bind test imports).
- Verification: one gate run for both tickets, listed in full in the P-170 completion note (`tickets/done/P-170-add-project-to-existing-project.md`): `:cli:test`, `launcherSync` + `build` (goldenTest, launcherCheck), `-p gradle-plugin check --rerun`, `e2eTest`, launcher unit tests, the manual acceptance flows with the JVM CLI and the native `gokt`: all green (goldens 396 + 9 debug, plugin 26 tests, e2e 23/23, check-launcher OK).
