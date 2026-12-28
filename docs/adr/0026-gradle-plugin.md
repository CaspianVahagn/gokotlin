# 0026 · The gokotlin Gradle plugin

## Status

Accepted (Gradle-side evidence complete; the IntelliJ GUI check of the sample is pending user verification, see `docs/ide.md`)

## Date

2026-12-03

## Context

S8-06: a gokotlin project outside this repository needs the ADR-0010 IDE analysis model and build/run tasks from one plugin line. ADR-0010 built the model as build logic of this repository's root `build.gradle.kts`; ADR-0022 fixed the plugin ID `io.github.caspianvahagn.gokotlin`; ADR-0001 keeps Kotlin compiler internals inside `frontend-bridge`.

## Decision

1. **A standalone build `gradle-plugin/`**, like `intellij-plugin/` (its tests do not run in the root `check`: `./gradlew -p gradle-plugin check`). This repository includes it with `pluginManagement { includeBuild("gradle-plugin") }`; a user project does the same for a checkout (`gokt init --local-rt`) or resolves it from a repository (ADR-0028). The Kotlin version is read from `gradle/libs.versions.toml` (one pin for the compiler and the plugin).
2. **The plugin applies the Kotlin Gradle plugin itself** (`org.jetbrains.kotlin.jvm`, a normal dependency on `kotlin-gradle-plugin` at the pinned version) and fails when another version is loaded: `gokotlin <v> needs the Kotlin Gradle plugin 2.5.0 ... but :app has X`. Only the Kotlin Gradle plugin's public API is used (`KotlinJvmProjectExtension`, `KotlinBasePlugin.pluginVersion`); no compiler internals, no `frontend-bridge` dependency.
3. **The analysis model** is the plugin's code: arguments of `Session.kt` (`-Xstdlib-compilation -Xallow-kotlin-package -Xdont-warn-on-error-suppression -no-stdlib -no-reflect -no-jdk -XXLanguage:+FullValueClasses -XXLanguage:-IntrinsicConstEvaluation`), no `kotlin-stdlib` on the compile classpaths, source roots `src/main/kotlin` + the generated `go.*` stubs (`build/gokt/bindings`) + the gokotlin stdlib sources, and `compile*` / `jar` / `test` / `process*` disabled unless `-PideProbe`.
4. **Toolchain** = the `goktToolchain` configuration, default dependency `com.github.CaspianVahagn.gokotlin:cli:<plugin version>` (its runtime classpath is the compiler), or an installed distribution (`gokotlin { goktHome }`, property `gokt.home`) for development in a checkout. The stdlib sources (`package kotlin`) are the resource `gokotlin-stdlib/` of `compiler-frontend-bridge` (ADR-0001); task `goktStdlib` extracts them into `build/gokt/stdlib`, the analysis' only stdlib. There is no separate stdlib artifact.
5. **`gokt-bind`:** task `goktBind` runs `go build` in a checkout of `bind/` (`gokotlin { bindDir }`), else `go install github.com/CaspianVahagn/gokotlin/bind@<version>`; the binary is `build/gokt/bin/gokt-bind` and is handed to `gokt` as `GOKT_BIND`. `GoBindings` uses a prebuilt `GOKT_BIND` and then needs no `bind/` sources (the only change in `compiler/driver`/`cli`).
6. **Tasks** (project with `go.mod`): `goktStubs` (`gokt stubs`), `goktBuild` (`gokt build`), `goktRun` (`--args="a b"`), `goktDebug` (`--break`, `--listen`), each a `javaexec` of `gokotlin.cli.MainKt` with the toolchain classpath; `goktBuild` and `goktStubs` declare their inputs (sources, `go.mod`, `go.sum`, the files of local `replace` targets, toolchain, Go version and environment, `gokt-bind`) and are up to date and cacheable since P-48; `goktRun` and `goktDebug` never are. Go and Delve are looked up on `PATH` with a message that says what to install; nothing is downloaded. A project without `go.mod` gets only the analysis model (the repository's golden/debug case modules).
7. **This repository's `ide-*` and `:stdlib` modules apply the plugin**; the IDE section of the root build only points it at `cli/build/install/gokt`, `bind/` and `stdlib/src` and keeps the golden/debug shared-stub tasks. `ideStubs` now depends on each module's `goktStubs`. `runTasks = false` there (a root `./gradlew goktRun` would otherwise run every module); the root `goktRun` / `goktDebug` with `-Pproject` stay as run configurations use them.

## Evidence

| Check | Result |
|---|---|
| TestKit, sample in a temp dir outside the repo, `includeBuild` of a copy of the plugin: `goktRun` | prints `HELLO PLUGIN`, `ababab`; stubs and `gen/` written |
| TestKit probe (`-PideProbe compileKotlin`) | 0 `e: file:` lines (go.* imports and the stdlib resolve); a `val x: Int = "x"` appended gives exactly 1 error at its line |
| TestKit: no `go` on PATH; wrong Kotlin version (unit) | `'go' was not found on PATH. Install Go ...`; `needs the Kotlin Gradle plugin 2.5.0 ... has 2.3.0` |
| Repository modules on the plugin: probe of `:stdlib`, `:ide-e2e-io_writer`, `:ide-e2e-gin_sqlite`, `:ide-cli-hello`, `:ide-golden-args`, `:ide-golden-go_iface_writer` | 0 `e: file:` lines (only the expected JVM backend failure), as before the migration |
| Release dry run (ADR-0028): scaffold from mavenLocal with only the published jars | `goktStubs`, bind install and `goktRun` work with no checkout |

## Consequences

- Q173 stays manual (Q223): the sync does not run tasks. Q224: the IntelliJ plugin does not yet clear the module SDK of a user project. Q225: Gradle must run on JDK 25. Q226/Q227: per-project bind binary and stdlib copy.
- A user project needs `repositories { mavenCentral() }` (Kotlin build tools) and a repository for the toolchain (`gokt init` writes both).
- The plugin version equals the gokotlin version (lockstep, T24); `gokotlin { version }` can pin the toolchain to another one.

## Alternatives rejected

- **Plugin as part of the root build** (`buildSrc`): not reusable by a project outside the repository.
- **Applying the Kotlin plugin from the user's `plugins` block, plugin only configures it:** two places to get the version wrong; the check would only report it.
- **Running the compiler in-process in a Gradle worker:** the Kotlin compiler embeddable would load next to Gradle's own Kotlin; a separate JVM per command keeps the classpaths apart and is the same code path as the CLI. (Amendment P-49, ADR-0032: `goktBuild` and `goktStubs` now run in a warm compiler *process* that the plugin keeps for the life of the Gradle daemon, still a separate JVM with its own class path and the same `gokotlin.cli` code as the CLI; the Worker API itself was rejected because its processes end with the build session.)
- **`idea-ext` sync triggers for `goktStubs`:** a third-party plugin the user would have to apply (Q223).

## Amendment 2026-12-27 (P-761): one project's output, one task

- Every task that runs `gokt` uses a shared build service of its project (`maxParallelUsages = 1`), so none of them overlaps another, and Gradle's snapshot of an output (build cache) is not taken while another task writes `gen/`. `goktRun` and `goktDebug` additionally `mustRunAfter` the other `gokt*` tasks, because they hold the service as long as the program runs.
- Ordering alone was rejected: it does not stop two tasks from overlapping with `--parallel`. A `gen/` of its own for the tests was rejected: `gokt test` and `go test ./...` read `gen/`, and the `//line` paths are those of `gen/`.
- Between processes (two shells, two Gradle builds) the native `gokt` takes `build/gokt.lock`: a file created exclusively, with the process number, touched every second, taken over when the process is gone or the file is 15 s old. Not `flock`: the launcher is one source for Linux, macOS and Windows.

## Amendment 2026-12-03 (P-03, owner decision 1): `gokt.yaml` is the config home

- Project settings live in `gokt.yaml` next to `go.mod`: `source` (Kotlin sources), `bind.transitive`, `bind.extra`. The CLI reads it (`ProjectLayout.load`), and the plugin reads **the same file** (never the reverse): the tasks run `gokt` in the project directory, which reads it, and the plugin reads it too for the analysis' source root and as a task input. Reason: `gokt build` from the shell, `goktBuild` and the native launcher of P-51 (which calls the JVM CLI directly) must generate the same `gen/`; a TestKit test builds one project with both and compares `gen/`.
- One parser, `compiler/driver/src/shared/kotlin/.../ProjectConfig.kt`, compiled into the driver and (as source copy, like `LocalReplaces`) into the plugin: a restricted YAML subset with `gokt.yaml:<line>` errors for anything else and for unknown keys, so neither the CLI nor the plugin takes a YAML dependency. The key set is small on purpose; the output directory is not configurable (`gen/` is in the import paths, `.gitignore`, run configurations and the IDE model).
- The `gokotlin {}` extension keeps only Gradle-specific values (`version`, `goktHome`, `bindDir`, `stubsDir`, `stdlibDir`, `addStubs`, `addStdlib`, `runTasks`). `sourceDir` stays as a view for modules without a `go.mod` (the repository's IDE modules): its default is `source` of `gokt.yaml`, and in a project with a `go.mod` a value that differs from `source` fails the gokt* tasks with a message naming both (one rule: the file wins, a second opinion is an error, not a silent override).
- Precedence of a setting that also has a flag or variable (`bind.transitive`): flag, `GOKT_BIND_TRANSITIVE`, `gokt.yaml`, default. `gokt.yaml` is part of the build digest (P-04) and of the inputs of `goktBuild` / `goktStubs` (P-48).
