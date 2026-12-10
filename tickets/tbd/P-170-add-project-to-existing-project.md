# P-170 · `gokt add app|lib` in an existing project: grow a single project into a workspace

| Field | Value |
|---|---|
| Stage / WP | tooling (CLI, native launcher, Gradle plugin), owner request 2026-12-10 (GK-002) |
| Depends on | P-169 |
| Route | major (owner request 2026-12-10) |
| Spec | `tickets/tbd/P-169-gradle-workspace-multi-program.md` (commands, marker blocks); ADR-0026; ADR-0045 |

## Goal
`gokt add app <name>` / `gokt add lib <name>` also work in an existing gokotlin project (one made by `gokt init` or set up by hand, e.g. genki), not only in a `gokt init --workspace` root: the existing project keeps working unchanged and the new project is added next to it in the same Gradle build.

## Design (owner direction; refine in the completion note)
- Default, no files moved: the existing project stays the Gradle root project (its `gokt.yaml`, `go.mod`, `src/`, its one `fun main`); the new project is a subdirectory `<name>/` with its own `gokt.yaml` / `go.mod` / `build.gradle.kts`, included in the root `settings.gradle.kts` marker block (P-169). `go.work` is created (or extended) with `use .` and `use ./<name>`. The root's `source` directory and `go.mod` do not see the subproject (a nested `go.mod` is its own Go module; check `gokt build` of the root ignores `<name>/src`).
- `--uses <lib>` on an app works across both: the new app can depend on the root project if the root is a library (no `fun main`), and `gokt add dep . <lib>` adds a dependency of the root project on a new library (`dependencies: - path: ./<lib>` written into the root `gokt.yaml`, preserving comments and order).
- The common real case: extract shared code. `gokt add lib core` in an app project, then the user moves packages into `core/`; document the steps; no automatic code move.
- A hand-written `settings.gradle.kts` / `build.gradle.kts` (plugin version in the root `plugins {}` with `apply`, a version catalog, `pluginManagement`): the root keeps its plugin declaration; the subproject applies the plugin without a version; the marker block is appended once. Anything that cannot be edited safely is an error with the exact lines to add by hand, and nothing is written.
- Optional flag `--move-root <dir>` (or a separate ticket if large): move the existing project into `<dir>/` and turn the root into a pure workspace (P-169 shape).
- JVM CLI and native launcher identical (`launcherSync`, `launcherCheck`).

## Acceptance criteria
- [ ] test: `gokt init app0` (single project), then in it `gokt add lib core` and `gokt add app app1 --uses core`; `./gradlew goktRun` (root app), `./gradlew :app1:goktRun`, `./gradlew goktTest`, `gokt run` in the root and in `app1` all work; the root's `gen/` and build digest are unchanged by the add
- [ ] test with a hand-written Gradle setup (version catalog or root `plugins { … apply false }`, copy the shape of `tests/e2e/*` or genki's build) and `gokt add dep . core`
- [ ] repeated / failed commands change no file; comments in `gokt.yaml` and user content in `.kts` kept
- [ ] `docs/dialect.md` (`gokt add`), docs site `start/` commands page; `./gradlew build launcherCheck`, `./gradlew -p gradle-plugin check` green; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
