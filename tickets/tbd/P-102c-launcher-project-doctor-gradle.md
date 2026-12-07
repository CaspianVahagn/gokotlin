# P-102c · Launcher: project readiness checks and a Gradle-aware command surface (tasks incl. custom ones, docs, stubs)

| Field | Value |
|---|---|
| Stage / WP | post-POC, part of P-102 |
| Depends on | P-102a, P-102b, P-101 (`goktSync`, owner 2026-12-07: P-101 before P-102c) |
| Route | scout |
| Spec | docs/ide.md (Gradle plugin task table), ADR-0026, ADR-0033, `launcher/src/main/kotlin/{Doctor,Project,Delegate,CommandTable}.kt`, `cli/.../CommandTable.kt` |

## Goal
Inside a gokotlin project, `gokt` knows whether the project is ready (Go, JDK, Gradle wrapper, mise config, plugin and `rt` versions, stubs), fixes what it can with a confirmation, and offers the Gradle plugin's tasks, including tasks the user registered, next to its own commands, with their documentation, all in the TUI of P-102a.

## Scope
- in:
  - **readiness check** (`gokt doctor` in a project, and a short version before `build`/`run` when something is off): `go.mod` and `rt` version vs the launcher / plugin version; `gokt.yaml`; Gradle wrapper present and executable, wrapper version, `gradle.properties` (configuration cache); `build.gradle.kts` plugin version; `mise.toml` / `.tool-versions` (java, gradle, go pins) and whether they match what is found; Go on PATH within ADR-0034's range; stubs present and newer than the sources' imports; each with status colour (pine ok, gold warning, love error) and a suggested fix; `--fix` / an interactive "fix?" applies the safe ones (`go get rt@<v>`, plugin version line, `gradle.properties`, run stubs)
  - **Gradle task discovery**: the plugin gains a task `goktTasks` (or the launcher parses `./gradlew tasks --all --console=plain`; ADR-0040 decides) that prints JSON of all tasks with group and description, so the launcher lists gokotlin tasks, api / export tasks and **custom registered tasks**; cached per project, refreshed when build files change
  - **command palette**: `gokt` without arguments in a project opens a list of the launcher's commands and the Gradle tasks with their documentation (from `CommandTable` and the task descriptions); Enter runs the selected one with a spinner / progress and streamed output; `gokt help <command|task>` shows the full text; `gokt tasks` lists them in plain mode
  - **harmony with Gradle**: when a wrapper exists, `gokt stubs` / `gokt sync` can delegate to `./gradlew goktStubs` / `goktSync` (P-101) so both paths write the same files; without Gradle the standalone path of today stays (`gokt init`, `build`, `run` with the JVM CLI)
- out: editing build scripts beyond the version line and `gradle.properties`; a Gradle Tooling API client in Go

## Acceptance criteria
- [ ] launcher tests for every readiness check on fixture projects (wrapper missing, old plugin, rt mismatch, mise pin mismatch, stale stubs) and for the task-list parsing including a custom task
- [ ] Gradle plugin TestKit test for the task-listing output (if the plugin task is chosen), `./gradlew -p gradle-plugin check` green
- [ ] plain mode unchanged where `launcherCheck` compares with the JVM CLI; `launcherCheck` green; JVM CLI `CommandTable` and launcher copy in sync (`launcher/testdata/command-table.txt`)
- [ ] docs: docs/ide.md, docs/release.md launcher section, docs site `start/commands.md` (palette, doctor, tasks), `reference/agents.md` (plain-mode flags agents should use); republished
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
