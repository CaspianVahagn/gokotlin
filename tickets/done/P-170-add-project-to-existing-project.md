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
- Date: 2026-12-10
- Summary:
  - `gokt add app|lib|dep` (P-169's code, `cli/.../Add.kt`, `launcher/src/main/kotlin/Add.kt`) works in any Gradle build with a `settings.gradle.kts`: the nearest one from the working directory upwards is the build; a nested project with its own `go.mod` that the settings do not include is refused (it would be another build). The existing root project stays as it is: its `gen/` and `build/gokt/last-build` are byte-identical after the adds (its sources are `src/main/kotlin`, a subproject's `go.mod` makes it a separate Go module, so neither `gokt build` nor `go ./...` sees it); only `settings.gradle.kts` changes (marker block appended once with an intro comment). `go.work` is created with `use .` (the root has a `go.mod`) and `use ./<name>`, `go` line = max(1.26, the root's).
  - The new project takes from the root: the module prefix (root `go.mod` module, else `gokt.modulePrefix`, else `example.com/<root dir>`), the `rt` require, and a `replace` of `rt` (a relative target gets one more `../`). The plugin: applied without a version when the root declares it (`id(...)` in the root `build.gradle.kts`, a version catalog alias `libs.plugins.*` naming the id, or an included plugin build); otherwise the project names the version and the output says which `apply false` line the root needs. Repositories are written into the project unless the settings have `dependencyResolutionManagement`; `mavenLocal()` is kept when the root uses it. A local checkout is recognised from `includeBuild("<X>/gradle-plugin")` or `goktHome = file("<X>/cli/build/install/gokt")` with `<X>/rt/go.mod`, and the project then gets the local build script.
  - `--uses .` / `gokt add dep . <lib>`: `.` names the root project; it can be a dependency only when it is a library (no `fun main`), and `add dep .` writes `- path: ./<lib>` into the root `gokt.yaml` after the items, keeping comments and order.
  - Tests: `cli/src/test/.../AddTest.kt` "a single project grows ..." (`gen/` and digest unchanged, `gokt build` says up to date, `gokt run` in root and `app1`, `gokt test`, `add dep .` then the root calls the library), "a hand-written project keeps its comments ..." (version catalog alias, own `pluginManagement` and `include`, commented `gokt.yaml`: exact expected text after `add lib core` + `add dep . core`), "a published build ..." (no version in the project when the root declares it, repositories, a root without the plugin), "outside a Gradle build, in a Groovy build and in a nested build ..." (nothing written). TestKit: "a project added to a single project ..." (`./gradlew goktRun` runs only the root program and says why `:app1:goktRun` is skipped, root build up to date and `gen/` unchanged, `:app1:goktRun goktTest`, `add dep . core` + probe of all three modules), "a hand-written build with a version catalog ..." (`alias(libs.plugins.gokotlin)`, a user task, comments kept; `goktRun :core:goktTest hello`). Launcher: same refusals in `launcher/src/test/kotlin/AddTest.kt`, the P-170 flow in `check-launcher.sh` step 3.
  - Docs: `docs/dialect.md` (`gokt add` incl. the "extract shared code" steps), docs site `start/commands.md`, `reference/agents.md`.
- Deviations from ticket/spec:
  - `--move-root` is not implemented: new ticket P-174 (Q515).
  - No automatic code move for "extract shared code" (as the ticket says); the steps are documented.
  - Root `plugins { ... apply false }` in a hand-written build is handled (the project applies without a version); a root that declares the plugin elsewhere (`buildSrc`, Groovy) is not recognised (Q514).
- Findings / open questions: Q514, Q515; P-174.
- Verification (both tickets, 2026-12-10):
  - `mise exec -- ./gradlew :cli:test --tests '*BuildFilesTest*' --tests '*AddTest*' --tests '*InitTest*' --tests '*LauncherTableTest*'`: green
  - `mise exec -- ./gradlew launcherSync`, then `mise exec -- ./gradlew build` (includes `:cli:test`, `goldenTest`, `launcherCheck`): BUILD SUCCESSFUL (goldenTest 396 passed + 9 debug passed, 0 failed; check-launcher OK incl. the new step 3 add flow)
  - `mise exec -- ./gradlew :cli:installDist && mise exec -- ./gradlew -p gradle-plugin check --rerun`: BUILD SUCCESSFUL, 26 TestKit tests passed (3 new)
  - `mise exec -- ./gradlew e2eTest`: 23 passed, 0 failed
  - launcher unit tests (`gokt-jvm test` in `launcher/`, also step 2 of launcherCheck): green, incl. 6 `AddTest` cases
  - manual, JVM CLI vs native `gokt` (`go build -o /tmp/gkbin/gokt ./gokt`), in a temp dir: `gokt init ws --workspace --local-rt <repo>/rt; cd ws; gokt add lib core; gokt add app app-a --uses core; (cd core && gokt add app app-b --uses=core); gokt add app app-a` (rc 1), `add lib type` (2), `add app x --uses app-a` (1), `add dep core app-a` (1), `add dep app-a core` (0, listed already), `add lib util`, `add dep app-b util`, broken markers (1, nothing written); `gokt init app0 --module example.com/app0 --local-rt <repo>/rt; cd app0; gokt add lib core; gokt add app app1 --uses core,.` (1, the root is a program); `gokt add dep . core` twice; `gokt add lib z` outside a build (1): stdout, stderr, exit codes and all files identical between the two.
  - manual, native `gokt` with `GOKT_JVM_HOME=<repo>/cli/build/install/gokt`: in `ws/app-a` (calls `core.greeting`) `gokt run` -> `HELLO, APP-A`, in `ws/app-b` -> `HELLO, GOKOTLIN`, `gokt test` in `ws/core` ok; in `app0`: `gokt build`, then the adds, `gokt run` -> `HELLO, GOKOTLIN`, sha256 of `gen/` + `build/gokt/last-build` identical before and after, `gokt run` in `app0/app1` -> `HELLO, GOKOTLIN`.
  - manual, JVM CLI + Gradle (local setup) in a temp dir: `./gradlew :app-a:goktRun :app-b:goktRun goktTest` and `./gradlew goktRun` (`:core:goktRun SKIPPED`, configuration cache reused on the second run); in `app0`: `./gradlew goktRun -q` prints only the root program, `./gradlew :app1:goktRun goktTest` ok.
