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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
