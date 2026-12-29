# IntelliJ IDEA setup for gokotlin sources

How the IDE analyses `.kt` files that use the gokotlin stdlib (`package kotlin` from `stdlib/src`) and Go packages (`import go.fmt.fprintf`). Design and evidence: [ADR-0010](adr/0010-ide-analysis-model.md).

## Checklist (once per clone)

1. Toolchain: `mise install` (Temurin 25). In IntelliJ: Settings > Build Tools > Gradle > **Gradle JVM** = the Temurin 25 of mise (`~/.local/share/mise/installs/java/...`).
2. **Open the repository directory** (File > Open) and import it as a Gradle project. Do not open a sub-directory.
3. **Never click "Configure Kotlin in project"** (the banner that appears on files the IDE thinks are unconfigured). It edits the root `build.gradle.kts`: a second `kotlin("jvm") version ...` next to the catalog alias (duplicate plugin request, the build fails) and `jvmToolchain(8)`.
4. Write the stubs once: run the shared configuration **ideStubs** (or `./gradlew ideStubs`), then sync Gradle (elephant icon). Repeat after you add or change an `import go.<pkg>` line. That includes a Go package imported as a qualifier (`import go.crypto.sha256`, then `sha256.new()`, ADR-0051): its qualifier is generated only for a package that some source imports that way (P-303), so until the next `ideStubs` / `gokt build` / `gokt bind` / `goktSync` the import and `sha256.` are `Unresolved reference` in the IDE, also when the package is bound already through `import go.crypto.sha256.*` or a member import. Taking the last such import out removes the qualifier again at the next run. The same run writes the compiler-shipped extension sources (P-98: `import gokotlin.http.*`) to `<bindings>/gokotlin-ext/`, so they resolve like the `go.*` stubs; repeat it after adding or removing such an import. Like the stubs, an extension file that declares a Go type by hand (`external class Group` of `gokotlin.concurrent`) suppresses `WRONG_MODIFIER_TARGET`, the error that a Kotlin/JVM analysis reports there (P-220, ADR-0038 amendment).
5. Wait for indexing; open `tests/e2e/io_writer/src/main/kotlin/Main.kt`.

## What resolves

| Source | Module | Resolves against |
|---|---|---|
| `stdlib/src/**` | `:stdlib` | itself (the only stdlib; bodyless declarations are suppressed per file) |
| `tests/e2e/<p>/src/main/kotlin`, `tests/cli/<p>/src/main/kotlin` | `:ide-e2e-<p>`, `:ide-cli-<p>` | `stdlib/src` + `<p>/build/gokt/bindings` (the `go.*` stubs) |
| `tests/golden/<case>/`, `tests/debug/<case>/` | `:ide-golden-<case>`, `:ide-debug-<case>` (one module per case, S8-04) | `stdlib/src` + the stubs of all cases under `build/gokt/ide/ide-golden/bindings` (`ide-debug`) |

**Which test directories are IDE modules** (Gradle property `gokotlin.ideModules`, set in `~/.gradle/gradle.properties` or with `-P`, then sync Gradle): by default only `apps`, the 27 projects of `tests/e2e` and `tests/cli`. The 488 golden and debug cases are one module each, and all of them together (about 515 modules) made a sync slow, memory-hungry, and failed once per module; add the ones you work on: `gokotlin.ideModules=apps,golden/try_*` (a glob over the case directory names), `apps,debug`, `all` or `none`. A case that is not a module is plain text in the IDE (no resolution); `goldenTest` does not depend on it.

Not available without the gokotlin plugin (below): gutter run icons for `fun main`, breakpoints that stop the Go program. Not available at all: gokotlin-specific diagnostics (an unsupported construct is only reported by `gokt build`), automatic stub regeneration.

Known limits:

- **Dependencies on other gokotlin projects (P-145, ADR-0045).** `dependencies:` in `gokt.yaml` makes the libraries' Kotlin sources part of the analysis: the Gradle plugin adds the source directory of every library as a source root next to the project's own, read-only by convention (edit a `path:` library in its own project; a `module:` library lives in the Go module cache, which is read-only on disk). `path:` libraries are known from `gokt.yaml` right away; `module:` ones (and the libraries' own `module:` dependencies, after version selection) are listed by `gokt stubs` / `gokt build` in `build/gokt/dependencies.txt`, so run `goktSync` (or `goktStubs`) once after adding or changing a `module:` entry, then sync Gradle. `goktBuild` and `goktStubs` are up to date only while the sources, `go.mod` and `gokt.yaml` of the `path:` libraries are unchanged. A `path:` library that is a project of the same Gradle build (a workspace, or a root project that is the library) is a module dependency instead (P-189, ADR-0045 amendment): its sources stay a root of its own module only, so IntelliJ does not see them twice. Not available: a library's `src/test/kotlin` (never compiled by the dependent project).
- **One module per golden / debug case (S8-04).** The cases are all in the default package, so they cannot share a module (`Redeclaration` across cases). Each case lives in its own directory `tests/golden/<case>/` (`<case>.kt`, `<case>.go`, `<case>.out`, ...; the runner and `-Pcase=<name>` are unchanged) and is its own Gradle module, 143 modules in all. They cost Gradle configuration time (about 0.4 s of a warm `./gradlew help`, measured in ADR-0010); the IDE sync shows them as a long list of modules. A new case is a new directory; the module appears at the next sync. All cases share one set of `go.*` stubs (`ideStubsGolden`, `ideStubsDebug`).
- The module list is computed from the directories present when Gradle syncs.
- Compile tasks of the IDE modules are disabled, so "Build Project" does nothing for them and a Kotlin compile never runs on gokotlin sources. `build` / `check` list them as SKIPPED.

## Running

Shared run configurations in `.run/` (Run widget, top right):

| Configuration | Does |
|---|---|
| `gokt run io_writer` | `./gradlew goktRun -Pproject=tests/e2e/io_writer`: builds with `gokt`, runs, output in the Run window |
| `gokt run (edit -Pproject)` | same for another project directory: Edit Configurations > Arguments, change `-Pproject=tests/cli/hello`; add `-Pargs="a b"` for program arguments |
| `goldenTest (one case, edit -Pcase)` | `./gradlew goldenTest -Pcase=go_iface_writer`: edit the case name |
| `e2eTest` | all `tests/e2e` projects |
| `ideStubs` | rewrites the binding stubs (projects, `ideStubsGolden`, `ideStubsDebug`) |

`gokt run` needs `go` on `PATH` for the IDE process (start the IDE from a shell with the mise environment, or set the PATH in the run configuration).

## Your own project: the Gradle plugin (S8-06, ADR-0026)

A user project is a Go module (`go.mod`) with sources in `src/main/kotlin` (spec 07, `gokt build`). One plugin gives it the model of this document and the tasks:

```kotlin
// build.gradle.kts
plugins { id("io.github.caspianvahagn.gokotlin") version "vX.Y.Z" }
repositories { mavenCentral() /* + JitPack for the toolchain, see docs/release.md */ }
```

`gokt init <dir>` writes this (and `settings.gradle.kts`, `go.mod`, a Gradle wrapper, `Main.kt`, `.run/` configurations). Before the first release the scaffold depends on a checkout: `gokt init <dir> --local-rt <checkout>/rt` (plugin as an included build, compiler from `<checkout>/cli/build/install/gokt`, so run `./gradlew :cli:installDist` there first).

| Task | Does |
|---|---|
| `goktTasks` | P-102c: prints every task of the project (the plugin's, Gradle's, and the ones the build script registered) with group and description as **one JSON line**, `[{"name":"deployDocs","group":"publishing","description":"..."}]`; run it with `-q` (`./gradlew -q goktTasks`). The native `gokt` reads it for `gokt tasks` and the palette (below). The listing is an input computed when the task graph is built, so the task is configuration-cache compatible; never up to date |
| `goktSync` | P-101: `goktStdlib`, `goktStubs`, `goktBuild` (when `runTasks` is on) and, when `api.txt` exists, `goktApiCheck`: the one task that brings a project up to date after a version bump or a changed `import go.*`. Up to date when nothing changed, configuration-cache safe. The IntelliJ plugin runs it after each Gradle sync (below) |
| `goktStubs` | `gokt bind` (the native `gokt` binds and writes the stubs itself, no compile and no JVM, P-252c): writes the `go.*` stubs to `build/gokt/bindings`, a source root of the analysis. Like `goktStdlib` and `goktBuild` (`gen/`) it writes only the files whose bytes changed and removes the stale ones, so a sync that changes nothing makes the IDE index nothing again (P-188). The stubs cover the imports of the tests too, whose files are inputs of the task (P-173); `goktBuild` leaves them in place. A Gradle sync runs no task (Q223): run `goktSync` (the IntelliJ plugin does) after changing an `import go.*`, a Go package imported as a qualifier included (`import go.crypto.sha256`: its qualifier is in the stubs only while a source imports it that way, P-303). P-435: the stubs also hold the root and first-level packages of the modules that `go.mod` requires directly (`bind.ide: false` or `GOKT_IDE_STUBS=0` turns that off), so a new `require` is enough for completion; `go.mod` and `GOKT_IDE_STUBS` are inputs of the task, a new `require` reruns it |
| `goktBuild` | `gokt build`: Kotlin to Go below `gen/`. Up to date when no input changed (P-48), and a cacheable task of the Gradle build cache; `goktStubs` too. `goktRun` and `goktDebug` never are. The compile runs in the compiler daemon of the user, which the shell and the other Gradle daemons share (P-254, below) |
| `goktRun` | `gokt run`; program arguments `--args="a b"`; runs after the other `gokt*` tasks of its project that the same build runs |
| `goktTest` | `gokt test` (P-45): compiles `src/test/kotlin` and `src/testFixtures/kotlin` with the sources (in the compiler daemon, as `goktBuild`) and runs `go test ./...` with the build tags and the package rule of `gokt test` (P-239; before P-252c the task ran its own `go test` without them); flags `--args="-run TestX -v"`; never up to date. The IDE analysis includes the test directory (`test` of `gokt.yaml`) and the test fixtures, `src/testFixtures/kotlin` (P-296, ADR-0052: helpers for the tests of several packages; the plugin adds both as source roots, and the `src/testFixtures/kotlin` of each `path:` dependency too (P-307; an input of `goktTest` / `goktStubs`), `gokt test` compiles the fixtures with the tests, `gokt build` does not, so a use from a main source is flagged by the next `gokt` build, not by the IDE) |
| `goktApiDump` | `gokt api-dump` (P-82): builds in export mode and writes the exported Go surface to `api.txt` (`gokotlin { apiFile }`); up to date and cacheable like `goktBuild` |
| `goktApiCheck` | `gokt api-check`: prints the `-` / `+` lines, and fails when something of `api.txt` is gone or changed; `--strict` (or `gokotlin { apiStrict = true }`) also fails for an addition. Part of `check` when `api.txt` exists; up to date while sources and `api.txt` are unchanged |
| `goktExport`, `goktExportCheck` | `gokt export --out <exportDir>` and `gokt export --check`: the library as a self-contained Go module tree (`gokotlin { exportDir }`, default `build/gokt/module`; point it into a repository to commit the tree; `--no-line` / `exportNoLine`). `goktExport` twice is byte-identical; the check fails when the tree is stale |
| `goktDebug` | `gokt debug`: headless Delve; `--break=Main.kt:5 --listen=127.0.0.1:2345`; needs `dlv` on PATH |
| `goktNative` | P-252c: the native `gokt` that every task above runs (it resolves the project, binds, decides whether anything changed and runs Go, and compiles in the compiler daemon, P-254). In a checkout (`bindDir` is a checkout's `bind/`) `go build ./gokt` there; else `go install github.com/CaspianVahagn/gokotlin/gokt@<version>`, first from the Go module cache alone (the cache as a `file://` proxy, so it works offline once the module is cached; `GOPROXY=off` would refuse `go install`'s deprecation lookup), then through the proxy. Lands in `build/gokt/bin/gokt`; `GOKT_NATIVE=<path>` uses that binary instead |
| `goktBind`, `goktApiTool`, `goktStdlib` | build `gokt-bind` and `gokt-api` (`go build ./cmd/gokt-api` in `bindDir`, else `go install ...bind/cmd/gokt-api@<version>`; both land in `build/gokt/bin`, the tasks above pass it as `GOKT_API`), extract the gokotlin stdlib sources to `build/gokt/stdlib`. `gokt-bind` itself: `go install ...bind@<version>`, or `go build` in `gokotlin { bindDir }` |

What it needs: Gradle on **JDK 25** (the compiler daemon that a task starts runs on it unless `GOKT_JAVA_HOME` names another JDK 25, Q225); `go` (and `dlv` for `goktDebug`) on the `PATH` of the Gradle process (the plugin names the missing tool and what to install); the Kotlin Gradle plugin 2.5.0 (the gokotlin plugin applies it; any other version is refused with a message). Compile tasks are disabled as in the repository modules; `./gradlew -PideProbe compileKotlin` is the probe below. The project settings (`source`, `bind.transitive`, `bind.extra`) are in `gokt.yaml` next to `go.mod`, read by the CLI and by the tasks alike (`docs/dialect.md`, project layout); the analysis' source root follows `source`. `gokotlin { }` keeps the Gradle values: `version`, `goktHome`, `bindDir`, `stubsDir`, `stdlibDir`, `addStubs`, `addStdlib`, `runTasks` (all with defaults) and `sourceDir`, which is only a view of `source` (set it for a module without `go.mod`; with a `go.mod` a different value fails the tasks). The analysis reads the stdlib from the extracted copy `build/gokt/stdlib` (Go-to-declaration opens it, Q227).

**One task at a time per project (P-761).** The tasks that run `gokt` share `gen/` and `build/gokt`, so those of one project never run at the same time, also with `--parallel` and the configuration cache; those of different projects do. `goktRun` and `goktDebug` are ordered after the other `gokt*` tasks of their project (`mustRunAfter`): in `goktRun goktTest` the tests run first, and a failing test keeps the program from starting. A build script that makes `goktBuild` or `goktTest` depend on `goktRun` gets Gradle's circular-dependency error. Between Gradle and a shell (or two Gradle builds) the lock of the native `gokt` does the same ([dialect.md](dialect.md)).

**Warm compiler: the compiler daemon (P-254, ADR-0032; before it the per-Gradle-daemon worker of P-49 / P-188).** The tasks do not start a JVM per compile: every task runs the native `gokt`, which compiles in the compiler daemon of the user and toolchain (`gokt serve`, [dialect.md](dialect.md#gokt-build--gokt-run-s8-01), "The compiler daemon"). One daemon serves the shell, every Gradle daemon (each worktree, each IDE window, TestKit runs) and the IDE sync, so the machine runs **one compiler JVM per toolchain version** instead of one or two per Gradle daemon; it is not a child of a Gradle daemon and outlives one that is killed. It lives in `~/.gokt/serve` (a unix socket and a token, both for the user only), compiles one build after the other with the environment of each build (`GOKT_BIND`, `GOFLAGS`, `PATH`, ... of that task), ends after 10 idle minutes, after 200 builds, when its heap stays above 60 % after a collection or its resident size above the heap limit plus 1 GiB, or when its toolchain changes, and never fails a build: when it cannot start, is busy for more than 2 minutes or dies, the compile runs in a JVM of its own. A hello world builds in 0.8 s and genki in 6-7 s once the daemon runs (`gokt build --no-cache`), against 4-5 s for the hello world with a JVM per compile. Switch it off with `-Pgokotlin.worker=false` (or `gokotlin { worker = false }`, which is `GOKT_SERVE=off`); `-Pgokotlin.worker.maxHeap=2g`, `-Pgokotlin.worker.restartAfter=200` and `-Pgokotlin.worker.idleMinutes=10` are the settings of a daemon that a task starts (a running one keeps its own: `gokt serve --stop`). `gokotlin.worker.maxProcesses` and `gokotlin.worker.slotDir` (P-188's machine-wide slots in `~/.gokt/workers`) are gone: there is one daemon per toolchain by construction; a leftover `~/.gokt/workers` can be deleted. `./gradlew --info goktBuild` shows the daemon that compiled (`gokt: compiling in the compiler daemon (pid 4711, build 3)`); `gokt serve --status` lists the daemons with their memory. The programs of `goktRun` and `goktDebug` are started by the native `gokt`, on the terminal of the task; a build with nothing to compile reaches no daemon. **JVM options and start-up cache (P-250):** the daemon runs with `-Xmx<maxHeap> -XX:MaxMetaspaceSize=512m` (G1), a JVM of its own with `-XX:+UseParallelGC -Xmx1536m -XX:MaxMetaspaceSize=512m` (`GOKT_JVM_OPTS` after both); both start from the toolchain's AOT cache in `~/.gokt/aot`, which the first build creates in the background (`GOKT_AOT=off` turns it off; [dialect.md](dialect.md#gokt-build--gokt-run-s8-01), "JVM settings and the start-up cache"). The Gradle daemon of a `gokt init` project gets `org.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g -XX:-HeapDumpOnOutOfMemoryError` in `gradle.properties`.

Module SDK (P-97, Q224): the IntelliJ plugin sets the module SDK of a gokotlin project's modules (`<project>`, `<project>.main`, `<project>.test`: a directory with `gokt.yaml`, or `go.mod` next to `src/main/kotlin`) to the empty `gokotlin` SDK (no classes, no JDK; P-223) after every sync and at project open, as for this repository's `ide-*` modules; with the Gradle JDK there, `String` / collections would get the members of `java.*` (false red: unresolved `isEmpty`, `contains` / `!in`, `withIndex` destructured as `Char`). Without the plugin: Project Structure > Modules > `<project>.main` > Module SDK = `<No SDK>` after each sync (and the "Setup SDK" banner, see "The IDE-analysis modules have no JDK" below).

Without the Gradle plugin the old way still works inside this repository: modules for `tests/e2e`, `tests/cli` are listed in `settings.gradle.kts` (the repository applies the plugin to them); put or link a project below `tests/cli/<name>`, run `ideStubs`, sync, and use `-Pproject=tests/cli/<name>` in the run configuration. `gokt bind` (alias `gokt stubs`) writes the stubs of the current project without compiling it; `gokt bind --sources <dir> --work <dir>` those of loose sources (the golden and debug cases, `ideStubsGolden` / `ideStubsDebug`).

### Manual verification of the sample in IntelliJ (pending user verification, S8-06)

The TestKit sample (`tests/plugin/sample`, Gradle side, see the Completion note of S8-06) cannot show the IDE. Reproduce with a scaffold from this checkout:

1. `./gradlew :cli:installDist`, then `cli/build/install/gokt/bin/gokt-jvm init /tmp/gk-sample --local-rt $PWD/rt` (needs `java` and `go` on PATH; `gokt-jvm init` runs the checkout's native `gokt`, which it builds into `build/gokt-native`, P-252d; `go run ./gokt init …` does the same without a JVM).
2. IntelliJ: File | Open `/tmp/gk-sample`, import as a Gradle project with the Gradle JVM = Temurin 25. Do not click "Configure Kotlin in project".
3. Run the shared configuration **goktRun** (or `./gradlew goktRun` in `/tmp/gk-sample`): `HELLO, GOKOTLIN`. With the gokotlin IntelliJ plugin nothing else is needed (see "goktSync after a sync" below); without it run `./gradlew goktSync` and sync Gradle.
4. Project Structure | Modules: `gk-sample.main` shows Module SDK `gokotlin` (the plugin sets it, P-97, P-223); `listOf(1).isEmpty()` and `1 !in listOf(2)` show no red.
5. Open `src/main/kotlin/Main.kt`: no red code; Ctrl+click `toUpper` opens `build/gokt/bindings/go/strings.kt`; Ctrl+click `println` opens a file below `build/gokt/stdlib/kotlin/`. Put `val x: Int = "x"` at the end: the error shows. Undo.
6. Record the result (and whether step 4 was needed) in the S8-06 ticket and Q224.

## Several projects in one Gradle build (P-169, P-170, P-174)

`gokt init <dir> --workspace` writes a Gradle root without a project of its own; `gokt add app|lib <name>` adds a gokotlin project as a subproject (`<name>/` with its own `go.mod`, `gokt.yaml`, `build.gradle.kts`), and it does the same next to an existing single project, which stays the root project (`docs/dialect.md`, `gokt add`). For the IDE each project is a Gradle module with the model of the section above: its own `build/gokt/stdlib`, `build/gokt/bindings` and analysis source roots. A library that an app lists (`dependencies: - path: ../core`) is a module dependency of the app's module (`implementation(project(":core"))`, P-189), so `import core.greeting` resolves in the app and Go-to-declaration opens `core/src/main/kotlin/...`; the library's directory is a source root of `core` only. The same holds when the root project is the library and a subproject lists `path: ..`. The plugin is declared once in the root (`apply false` in a workspace, applied in a root project) and shared by all modules: one warm compiler for the build. `.run/<name>-goktRun` / `-goktDebug` run `:<name>:goktRun`.

Checked without the IDE (TestKit, `GokotlinPluginTest`): `./gradlew -PideProbe --continue :app-a:compileKotlin :app-b:compileKotlin :core:compileKotlin` reports no `e: file:` line for a workspace of a library and two apps, nor for a root project that uses a library (`gokt add dep . core`). For the IDE the TestKit test reads the source sets and the resolved `compileClasspath` of every project: no directory is a source root of two projects, and an app depends on the library project. Before P-189 the library's directory was a source root of its own module and of each app that lists it, and IntelliJ reported every declaration of the library as a conflict with itself ("Conflicting overloads", "Redeclaration"; Q511). The probe keeps the library sources as a source root of the app (`-PideProbe` only): it compiles each project on its own, and a project dependency would need the library's JVM classes. The go imports of an app's tests are stubbed only when the app's sources import the same package (`gokt bind` reads the sources, not the tests; Q512).

After `gokt add app|lib <name> --move-root <dir>` (P-174) the root project is the subproject `:<dir>`: reload the Gradle project in IntelliJ (the old root module's `.idea/` state, run configurations other than `.run/` and breakpoints still name the old paths; gokt does not touch `.idea/`). The `.run/` configurations are rewritten to `:<dir>:goktRun` / `:<dir>:goktDebug`.

## The native `gokt` next to Gradle (P-102c)

Inside a project `gokt` knows about the Gradle build. It is an addition: every command typed with arguments (`gokt build`, `gokt run`) still passes the output of the JVM CLI through unchanged.

- **`gokt` without arguments on a terminal** opens the palette: a filterable list (type to filter) of the commands of `gokt` and of the Gradle tasks of the project, `gokotlin` group first, custom tasks included, each with its description; Enter runs it (a Gradle task through `./gradlew`, its output streamed; a command that needs arguments asks for them). Without a terminal (`--plain`, `CI`, a pipe) or under `--yes`, and outside a project, it prints the usage and exits 2 as before.
- **`gokt tasks [--refresh] [--json]`** prints the same list as lines (`--json`: one JSON line, `[{name, kind, group, description}]`, for scripts and agents); **`gokt help <command|task>`** prints the help of a command (`gokt <command> --help`) or the description of a task and Gradle's `help --task` text; a Gradle task can be typed directly (`gokt goktSync`) once it is in the list.
- **Where the list comes from:** `./gradlew -q goktTasks` (the plugin task above); a project whose plugin has no `goktTasks` is read from `./gradlew tasks --all`. The answer is cached in `build/gokt/tasks.json` and used while `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, the wrapper properties, `gokt.yaml` and `go.mod` (size and modification time) are unchanged and the `gokt` version is the same; `--refresh` asks again. A project without a `gradlew` has no Gradle tasks, only the commands.
- **`gokt sync`** runs `./gradlew goktSync` when there is a wrapper and the plugin line, else `gokt bind` and `gokt build`, which write the same `build/gokt/bindings` and `gen/` (the Gradle path also extracts the stdlib sources and runs the API check). `gokt stubs` / `gokt bind` stay the JVM compiler's command (their output is compared byte for byte with the JVM CLI); `gokt doctor --fix` repairs stale stubs through `./gradlew goktStubs` when there is a wrapper, else through `gokt bind`.
- **`gokt doctor`** in a project adds a readiness section (below the toolchain lines), each line `ok` (pine) / `warn` (gold) / `FAIL` (love) with a fix or a todo: Go on PATH (1.26 or newer); the plugin line of `build.gradle.kts` against this `gokt`; `rt` in `go.mod` against the plugin version (a `replace` with a checkout is fine); `gokt.yaml`; the Gradle wrapper (present, executable, version 8.14 to 9.8, the range of the Kotlin Gradle plugin 2.5.0); `gradle.properties` (`org.gradle.configuration-cache=true`); `mise.toml` / `.tool-versions` pins of `java`, `gradle` and `go` against the JDK `gokt` uses, the wrapper and `go env GOVERSION`; the stubs (every `import go.*` of the sources has a stub in `build/gokt/bindings`, and a package imported as a qualifier, `import go.crypto.sha256`, was written with its qualifier: `build/gokt/bindings/qualifiers.txt` lists it, P-303). **`--fix`** applies the safe fixes, each after a confirm on a terminal: `go get ...rt@<plugin version>`, the version of the plugin line, the configuration cache line, `chmod +x gradlew`, regenerating the stubs; it checks again after each round (a new plugin version makes the `rt` version a finding). `--yes` applies them without asking; plain mode without either only reports. Mise pins and a missing wrapper have a todo, no fix.
- **At the root of a workspace (P-172)**, which has no `go.mod` (`gokt init --workspace`; a directory with a `settings.gradle.kts` whose `include(...)` lines name directories with a `go.mod`, or that holds the `gokt:projects` markers), the palette, `gokt tasks`, `gokt help <task>` and typed task names work on the whole build: `./gradlew -q goktTasks` there prints one line per project, every task carries the Gradle path of its project (`"project":":app-a"`), and the tasks of the projects are listed by path (`:app-a:goktRun`, `:core:goktTest`), which `./gradlew` in the root runs. The cache in the root's `build/gokt/tasks.json` also follows the `build.gradle.kts` and `gokt.yaml` of every project. `gokt sync` runs `./gradlew goktSync` in the root (every project), or `gokt bind` + `gokt build` in each project without a wrapper or plugin line; `gokt doctor` checks Go, the root's plugin version, wrapper, `gradle.properties` and tool pins (fixes apply to the root's files; in a local setup the plugin is the included build of the checkout, an info line instead of a warning, also in a project) and prints one line per project (`ready`, or its first problem and "gokt doctor in `<project>/`"). Inside a project nothing changes; `gokt build|run|test` stay per project. A plugin before P-172 prints no project paths: several lines are then read from `./gradlew tasks --all`.
- Before `build`, `run`, `test` and `debug` on a terminal a short summary (at most three lines, on stderr) names the problems and points to `gokt doctor`; in plain mode nothing is added.

## goktSync after a sync (P-101, Q223)

A Gradle sync runs no task, so after a version bump or a changed `import go.*` the IDE showed stale or missing `go.*` stubs until someone ran `goktStubs`. `./gradlew goktSync` is the one task for that (stdlib sources, stubs, `gen/`, `goktApiCheck` with `api.txt`). The IntelliJ plugin runs it after each Gradle sync of a project with gokotlin modules, through the external-system task API: in the background, visible and cancellable in the Build tool window, then it refreshes `build/gokt/bindings`, `build/gokt/stdlib` and `gen/` in the VFS. Settings | Tools | gokotlin | "Run goktSync after Gradle sync" (default on) turns it off.

**A new dependency (P-435).** `go get github.com/x/y` (or a `require` line) and `./gradlew goktStubs` (or `goktSync`, or `gokt bind`): the stubs of `y`'s root package and its first-level packages are in `build/gokt/bindings` before any source imports them, so completion and auto-import offer them. Write the import (or accept the auto-import) and the compile binds the package it names. The module must be in the Go module cache (`go get` puts it there); `// indirect` requirements, `rt` and `dependencies:` modules are not stubbed, a module with more than 40 such packages only with its root package (name more in `bind.extra`). The IDE still needs the run of `goktStubs`: reacting to a `go.mod` edit without it is P-436.

- No loop: the task itself triggers no sync. When the run made a source root that did not exist at sync time (`build/gokt/bindings` or `build/gokt/stdlib`, first open of a fresh clone) or changed `dependencies.txt`, the plugin asks for one more import per Gradle build after `goktSync`; the import it triggered never runs `goktSync` again. The decisions are `GoktSyncPlan` and `GoktAutoSyncPlan.reimportNeeded` (unit tests in `GoktSyncRunnerTest`, `GoktAutoSyncPlanTest`).
- **Memory (P-464).** Gradle starts another daemon for every request that arrives while one is busy, so the plugin runs one thing at a time per IDE project: one `goktSync` for all gokotlin projects of a Gradle build, then at most one re-import of it. The run gets `--max-workers` by the available memory (1 to 4, `GoktSyncMemory`). Below 3 GB nothing starts, and a balloon says that the stubs may be out of date. On macOS the available memory is not known: two workers, no lower limit.
- Without the IntelliJ plugin: run `./gradlew goktSync` yourself, or let IntelliJ do it: Gradle tool window | right-click `goktSync` | Execute After Sync, or the third-party gradle-idea-ext plugin (`afterSync(tasks["goktSync"])` in `idea.project.settings`). Neither is required in a user build, the gokotlin Gradle plugin does not depend on gradle-idea-ext.
- A hand-written `goktSync` in a `build.gradle.kts` (e.g. the playground's) clashes with the plugin task: delete it.

Manual check (pending owner verification, P-101), IntelliJ IDEA 2026.2.3 with the plugin installed:

1. `gokt init /tmp/gk-fresh` (or a fresh clone of a scaffolded project: no `build/`, no `gen/`), File | Open, import as a Gradle project.
2. After the sync the Build tool window shows a `goktSync` run, then a second, shorter import. `Main.kt` ends with no red `go.*` imports and no manual task run.
3. Another sync: `goktSync` runs once (up to date, seconds), no second import, no loop.
4. Settings | Tools | gokotlin: turn "Run goktSync after Gradle sync" off, change an `import go.*`, sync: no task runs.
5. Record the result in the P-101 ticket and Q223.

## goktSync when go.mod, gokt.yaml or a go import changes (P-436)

The after-sync run above covers a Gradle sync only. Adding a `require` (`go get`, `gokt add dep`, an edit), changing `gokt.yaml` or adding an `import go.*` line left the stubs stale, and the index sometimes picked up stub files written outside the IDE only after Invalidate Caches / Restart. The plugin now watches for these changes:

- **Triggers.** A VFS listener (`AsyncFileListener`) sees a change, creation, deletion, copy or move of `go.mod` or `gokt.yaml` in a gokotlin project directory (events below `build/`, `gen/` and `.gradle/` are ignored). A save listener (`FileDocumentManagerListener`) compares the set of `import go.*` lines of a saved `.kt` file under `src/` with the set the plugin saw before (the first time: the file on disk); only a changed set triggers, not any other edit.
- **Only in a Gradle build (P-653).** A directory that no imported module belongs to and that has no `build.gradle[.kts]` / `settings.gradle[.kts]` of its own, such as a `.genki/` in a Go project, gets no Gradle run; when it is set up without Gradle it gets `gokt bind` (above). A build that is not imported yet (a new project, a subproject just added) is synced.
- **Debounce, single flight.** One queue per IDE project (`GoktSyncQueue`): changes within 1.5 s, in any number of project directories (a branch switch), collapse into one run, at most one `goktSync` runs per project (also not together with the after-sync run), a change during a run schedules exactly one more. A run that is itself followed by changes (a `goktSync` that rewrites `go.mod`) is repeated at most twice, so it cannot loop.
- **Refresh.** After the run `build/gokt/bindings`, `build/gokt/stdlib`, `build/gokt/dependencies.txt` and `gen/` are refreshed recursively and synchronously (`VfsUtil.markDirtyAndRefresh(false, true, true, ...)`, on a background thread), so the indexer sees the new stub files at once; no cache invalidation.
- **Re-import.** The Gradle project is re-imported only when `dependencies.txt` changed (new source roots) or a source root did not exist before the run; the re-import is flagged as ours and runs nothing (the same no-loop guard as the after-sync path). A failed run re-imports nothing.
- **Setting.** Settings | Tools | gokotlin | "Update the stubs when go.mod, gokt.yaml or go imports change" (default on). The content of the stubs comes from `gokt bind` (P-435: stubs for required modules that are not imported yet); this feature only runs the task.
- The decisions are `GoktAutoSyncPlan` and `GoktSyncQueue` (unit tests in `GoktAutoSyncPlanTest`); the listeners are `GoktAutoSync.kt`, the run is `GoktSyncRunner.runAuto`. Not exercised in a headless IDE: the listeners and the run are checked by hand (below).

Manual check (pending owner verification, P-436), IntelliJ IDEA 2026.2 with the plugin installed, a scaffolded project that is imported and green:

1. Add a `require github.com/google/uuid vX.Y.Z` line to `go.mod` (or `gokt add dep`) and save. Within a few seconds the Build tool window shows a `goktSync` run; with P-435 stubs, `import go.github.com.google.uuid` completes (and its first-level calls) without any Gradle sync.
2. In `Main.kt` type `import go.crypto.sha256` and save (Ctrl+S, or leave the editor). `goktSync` runs once, then `sha256.` resolves and completes without a Gradle sync and without Invalidate Caches.
3. Edit something else in `Main.kt` and save: no run. Save `go.mod` three times within a second: one run.
4. Edit `go.mod` while a run is in flight: exactly one more run follows. No endless runs.
5. Settings | Tools | gokotlin: turn the new setting off, change `go.mod`: no run.
6. Record the result in the P-436 ticket.

## A gokotlin project without Gradle

A directory with `gokt.yaml` and `go.mod` that no Gradle build covers (a pipeline in `.genki/`, a tool in `tools/x/`) gets highlighting, completion, navigation and errors with the gokotlin plugin alone: no build file, nothing written into the project.

**Set it up.** Needs the gokotlin IntelliJ plugin, `gokt` (0.21.0 or newer) and `go` installed. Open the project, trust it, and answer "Set up gokotlin in .genki?" with **Set Up**. The first time takes as long as a `gokt bind` (seconds; it can download the modules of `go.mod`), the next open of the project has the files at once. **Don't Ask Again** is kept; right-click `gokt.yaml` or its directory in the Project view for **Set Up gokotlin** (also after a failure) and **Remove gokotlin Setup**.

**Keeping it current.** Save a changed `go.mod` or `gokt.yaml`, or a new or changed `import go.*` line, and the stubs follow (also a `go.mod` that `go get` wrote in a terminal). A save that changes none of these starts nothing. Settings | Tools | gokotlin | "Update the stubs when go.mod, gokt.yaml or go imports change" turns it off; the next project open still runs `gokt bind` once. A `.kt` file that something else writes (a `git pull` that adds an `import go.*` and no `require`) is picked up with **Set Up gokotlin** or the next project open.

**Run and debug.** A directory inside a project has no Run / Debug icon on `fun main`: `gokt run` would write `gen/` and `build/` into it. To run it anyway, right-click in `fun main` > **Run 'gokt ...'** (or add a run configuration of type **gokotlin**), or open the directory itself as the project, which has the icons. Breakpoints work in both.

**What the plugin does** (ADR-0067):

- **Detection** (`GoktDirectoryScan`): at project open and when a `gokt.yaml`, a `go.mod` or a directory appears. Hidden directories are searched. Skipped: output, dependency and tool directories (`build`, `node_modules`, `vendor`, `.git`, ...), directories that the project excludes or the IDE ignores, resource roots, Git worktrees, symbolic links. The search goes level by level, 8 levels and 200,000 entries at most, and names 20 directories at most. In a project with a Gradle build that is not imported yet it only asks after the import.
- **Question:** once per open project, in a trusted project only. Nothing runs before the answer. The answers are in `gokotlin-directories.xml` of the IDE's configuration, by the path of the directory, never in the project, and Settings Sync does not share them.
- **Run:** `gokt bind --out <work>/gokt` in the directory, through the queue of `goktSync` (P-436) and its memory limit (P-464), one at a time in the whole IDE. No Gradle. `<work>` is `<IDE system directory>/gokotlin/projects/<name>-<digest>`; it is deleted when the directory is gone or the setup is removed. `gokt` and `go` are found as for Run, without the `gokt-jvm` of a checkout above the project.
- **Refresh** (P-684): the triggers of "goktSync when go.mod, gokt.yaml or a go import changes" (below) start `gokt bind` instead. The source directories are those of the last run (`source:`, `test:` and the fixtures of `gokt.yaml`), and the first save of a `.kt` file below `src/` that none of them has (a first test) runs it too. The new stubs are read into the index; the module changes only when its roots do (a new dependency with Kotlin sources, a new source directory).
- **Module** (`GoktWorkspaceModules`): `gokt-genki` with the source, test and fixture directories, the sources of the `dependencies:`, the stubs and a stdlib copy of its own, the gokotlin SDK, and the compiler arguments of ADR-0010 in a Kotlin facet. It is not saved to `.idea/` or `*.iml`; each project open adds it again from the work directory, then runs `gokt bind` once. A library whose sources belong to an imported Gradle module or to another such directory becomes a dependency on that module.
- **It goes away** when a Gradle import covers the directory, the directory is gone, the setup is removed or the project is no longer trusted.
- **Failures** (no `gokt`, no `go`, offline, a `gokt` older than `--out`, too little memory) are one message each; the module of the last good run stays.

**Cost** (`.genki/` of this repository, Go module cache warm, in the test IDE, P-683):

| | First setup | Unchanged reopen |
|---|---|---|
| Open to module | 10 to 17 s | 0.1 s |
| Indexes | 1.6 to 3 s | 0 |
| `gokt bind` (largest child process) | 13.6 s, 1195 MB | 2.0 s, 52 MB, in the background |

The check in a real IDE window is in P-685 (pending owner verification).

## A nullable result in an implementation of a Go interface (P-315, ADR-0048 amendment)

A Kotlin class that implements a Go interface may return `null` for a result that the stub declares non-null and checks (`override fun getExpirationTime(): NumericDate? = null` against jwt's `Claims`, [docs/dialect.md](dialect.md) "Nullability of a Go result"). `gokt build` accepts it; the IDE's Kotlin analysis does not know the rule and marks the return type red (`RETURN_TYPE_MISMATCH_ON_OVERRIDE`, "Return type ... is not a subtype of the return type of the overridden member"). K2 does not let `@Suppress` hide that error. The marker is IDE-only: accept it, or narrow the member to `T` where it never returns `null`. Q784 tracks a highlight filter in the gokotlin IntelliJ plugin.

## Files with excluding `@file:GoBuild` (P-128, ADR-0042)

Two Kotlin files with constraints that exclude each other (`@file:GoBuild("cgo")` / `@file:GoBuild("!cgo")`) may declare the same top-level name; `gokt build` compiles each selection of files on its own, so it never sees the clash. The Kotlin plugin of the IDE analyses all files of the source root at once, so it reports what the Kotlin frontend reports for two functions with one signature in one package:

- `Conflicting overloads` (`CONFLICTING_OVERLOADS`, `REDECLARATION` for a property or class) on **each** declaration, and
- `Overload resolution ambiguity` (`OVERLOAD_RESOLUTION_AMBIGUITY`) at every call of the name from a file without a constraint.

Finding (the diagnostics come from the Kotlin frontend that `gokt` embeds, checked there with two files that declare `fun mode()`; the IntelliJ rendering itself is **pending user verification**): the markers are IDE-only, the build is green. `@Suppress` hides them: `@file:Suppress("CONFLICTING_OVERLOADS", "REDECLARATION")` on the constrained files removes the declaration markers (it also silences the compiler, which has nothing to say there), `@Suppress("OVERLOAD_RESOLUTION_AMBIGUITY")` on the caller removes the ambiguity marker in the IDE; in the compiler that suppression only turns the error into an unresolved call, so use it for code that every selection compiles in the IDE alone and do not rely on it for a build that has two files in one selection.

Recommended setup, no IDE plugin feature involved:

1. Keep the constrained files **small**: only the leaf declarations that differ (`driver()`, `dsn()`), the rest of the program in unconstrained files. The markers then sit on a few lines.
2. Either accept the red markers (the project builds and tests regardless), or add the file-level `@file:Suppress` above to the constrained files and `@Suppress("OVERLOAD_RESOLUTION_AMBIGUITY")` to the few callers.
3. Where a name need not be shared, give the variants **distinct Kotlin names** and the same Go name: `@GoName("Driver") fun driverCgo()` in the `cgo` file and `@GoName("Driver") fun driverPure()` in the `!cgo` file; a caller that needs one of them must itself be in a constrained file. This gives no markers but only helps when the callers are constrained too.

The tags for the Go packages that the program imports (`--tags`, `build.tags`) are separate: they change the stubs that `gokt bind` writes, so run `gokt bind --tags fast` (or the plugin's `goktStubs` task in a project with `build.tags` in `gokt.yaml`: the task runs `gokt`, which reads the file) to see the stubs of that variant in the IDE.

## Checking the setup without the IDE

`./gradlew -PideProbe :ide-e2e-io_writer:compileKotlin` runs the same K2 frontend and checkers on the same source roots and ends after the analysis (P-265). With `-PideProbe` the plugin registers `goktProbe`, which runs Kotlin's metadata compiler (`KotlinMetadataCompiler`, `-Xtarget-platform=JVM`, the arguments of the IDE model: `-Xstdlib-compilation`, `-Xallow-kotlin-package`, `-XXLanguage:+FullValueClasses`, `-XXLanguage:-IntrinsicConstEvaluation`), and `compileKotlin` depends on it and does no work of its own. Zero lines starting `e: file:` and `BUILD SUCCESSFUL` mean no unresolved reference or type error; an error prints `e: file:///path/File.kt:line:col message` as the Kotlin Gradle plugin does, and fails the build. Before P-265 the JVM pipeline ran Fir2Ir and the JVM backend after the analysis and ended in `Class kotlin/ranges/ClosedRange is not found` (the gokotlin stdlib has no JVM symbols; Kotlin 2.5.0 has no option that stops the JVM pipeline after the frontend). Add `:stdlib:compileKotlin` for the stdlib. Run it with `--continue` over several projects to see every project's errors.

## The IDE-analysis modules have no JDK (S8-13, ADR-0014)

IntelliJ ignores `-no-jdk`; with the toolchain JDK as module SDK K2 maps `kotlin.String` / collections to `java.lang` / `java.util` (false errors in `stdlib/src/kotlin/String.kt`, `isEmpty` unresolved). The probe above cannot see this (it honours `-no-jdk`). The gokotlin plugin (below) therefore replaces the module SDK of the `ide-*` and `stdlib` modules (and of a gokotlin project's modules, P-97) after every Gradle sync and at project open.

Since P-223 the replacement is the **`gokotlin` SDK** (type "gokotlin (no JDK)"), not `<No SDK>`: an SDK with no home and no class roots, so no JDK class reaches the module, exactly as with no SDK. The plugin creates it once in the IDE's SDK table (Project Structure | Platform Settings | SDKs) on the first sync or project open and reuses it in every project; it cannot be created by hand ("+" does not offer it) and roots cannot be added to it. A module that an older plugin version left on `<No SDK>` is moved to it. The JVM modules of the repository (`compiler/*`, `cli`, ...) and the project SDK keep their JDK. Removing the SDK from the table is harmless: the next sync or project open creates it again. If you uninstall or disable the plugin, set those modules to `<No SDK>` (below); a module that still names the `gokotlin` SDK then has an SDK IntelliJ cannot resolve.

Without the plugin: Project Structure | Modules | the `ide-*` / `stdlib` modules | Dependencies | Module SDK = `<No SDK>`; a Gradle sync resets it. Those files then show the Kotlin plugin's "Project JDK is not defined / Setup SDK" banner (it shows on every Kotlin file of a JVM module whose SDK is none): do not click "Setup SDK". To hide it without the plugin, uncheck Settings | Advanced Settings | Kotlin | "Enable Kotlin autoconfiguration" (`kotlin.enable.autoconfiguration`); that also hides the "Configure Kotlin in project" banner, but for every project in that IDE.

Manual check (verified by the user 2026-12-02: errors gone, S8-13), IntelliJ IDEA 2026.2.3 with the plugin installed, after a Gradle sync:

1. `stdlib/src/kotlin/String.kt` and `tests/e2e/gin_sqlite/src/main/kotlin/app/web/Handlers.kt` show no errors.
2. `"x"[0]` has type `Byte`; Ctrl+click on `isEmpty` in `Handlers.kt` opens `stdlib/src/kotlin/String.kt`.
3. Project Structure | Modules: the `ide-*` / `stdlib` modules show Module SDK `<No SDK>` (also after a second sync).
4. `stdlib/src/kotlin/collections/Aggregates.kt` has no `iterator()` ambiguity.
5. Record the result in the S8-13 ticket and Q187.

Before P-223 the plugin set `<No SDK>`, and gokotlin files showed the "Project JDK is not defined / Setup SDK" banner (Q189). With the `gokotlin` SDK the banner's condition (module SDK is none) no longer holds.

### Manual check of the gokotlin SDK (pending user verification, P-223)

Headless tests (`GoktModuleSdkTest`) cover the SDK logic, the Kotlin plugin's banner provider on a `.kt` file, and that K2 resolves no `java.lang` / `java.util` class in such a module. Not covered: a real Gradle sync, Project Structure, and the S8-13 errors under `-Xstdlib-compilation`. IntelliJ IDEA 2026.2.3 with the plugin built from this checkout (`./gradlew -p intellij-plugin buildPlugin`, install the zip from `intellij-plugin/build/distributions/`):

1. Fresh clone, open it, sync Gradle (Gradle JVM = Temurin 25). Wait for the sync and the plugin's `goktSync` to finish.
2. Open `stdlib/src/kotlin/String.kt`, `stdlib/src/kotlin/Lazy.kt`, `stdlib/src/kotlin/collections/Aggregates.kt` and `tests/e2e/io_writer/src/main/kotlin/Main.kt`: no "Project JDK is not defined / Setup SDK" banner, no red code; `"".isEmpty()` and `1 !in listOf(2)` resolve; no `iterator()` ambiguity in `Aggregates.kt`.
3. In `Main.kt` change a line to `val w: Int = Upper(out)`: the type error is shown. Undo.
4. Project Structure | Modules: the `ide-*` / `stdlib` modules show Module SDK `gokotlin`; `compiler.*` and `cli` still show the JDK. Platform Settings | SDKs: exactly one `gokotlin` entry, not red; opening it shows no error and no class path to edit. Close with Cancel.
5. Sync Gradle again, then close and reopen the project: steps 2 and 4 still hold, still one `gokotlin` SDK.
6. A `gokt init` project (the sample of "Manual verification of the sample in IntelliJ" above): open its `src/main/kotlin/Main.kt`: no "Setup SDK" banner; Project Structure shows Module SDK `gokotlin` for `<project>.main`, and the same single `gokotlin` SDK.
7. Note whether the "Configure Kotlin in project" banner shows on any of these files (Q177 c). Do not click it.
8. Record the result in Q189 (and Q177) and in the Completion note of P-223.

## Manual verification (pending user verification, S8-03)

Cannot be done headlessly (a second IDE instance cannot import the Gradle project without the GUI). In a fresh clone:

1. Follow the checklist above.
2. `tests/e2e/io_writer/.../Main.kt`: no red; `fprintf`, `Writer`, `Builder` resolve; Ctrl+click `fprintf` opens `build/gokt/bindings/go/fmt.kt` with its KDoc; Ctrl+click `println` opens `stdlib/src/kotlin/...`; parameter hints and completion work (`out.` lists the `Builder` members).
3. Change `val w = Upper(out)` to `val w: Int = Upper(out)`: the error is shown. Undo.
4. Open `stdlib/src/kotlin/Lazy.kt` and `String.kt`: no red. If `String.kt` / `Aggregates.kt` show errors about `CharSequence!` or `Iterator`, the IDE put the JDK on the module (ADR-0010 "Not verified"): report it.
5. Run `gokt run io_writer`: prints `HELLO WORLD, 42`, `SECOND LINE`, `true`, `3`, `31`. Run `goldenTest (one case)`.
6. Record the result in the S8-03 ticket.

## Manual verification of the golden / debug modules (pending user verification, S8-04)

After `./gradlew ideStubs` and a Gradle sync (expect a longer sync: 157 modules; note the time):

1. Open `tests/golden/go_iface_writer/go_iface_writer.kt` and `tests/golden/args/args.kt` side by side: no red code in either (`fprintf`, `Writer` resolve to the stubs, `println` to `stdlib/src`); the Project view shows each file in its own module `ide-golden-<case>`.
2. Put `val brokenProbe: Int = "x"` at the end of `args.kt`: only that file shows the error. Undo.
3. Open `tests/debug/fib/fib.kt`: no red.
4. Run `goldenTest (one case, edit -Pcase)` with `-Pcase=args`.
5. Record the result and the sync time in the S8-04 ticket.

## IntelliJ plugin: breakpoints, Debug and Run on `fun main` (S8-09, ADR-0012)

`intellij-plugin/` is a standalone Gradle build (IntelliJ Platform Gradle Plugin 2.20.1). It is not part of `./gradlew check`.

| What | Value |
|---|---|
| Supported IDE builds | `sinceBuild` **262**, `untilBuild` **263.\*** (IntelliJ IDEA 2026.2.x and 2026.3.x; tested on IU-262.10968.63 and IU-263.8311.190). Outside the range IntelliJ disables the plugin on an IDE update, and gokotlin modules fall back to the JDK as module SDK (false red: loop variables of a `List` lose their type). Change both in `intellij-plugin/gradle.properties` when you test another release |
| Needs | the bundled Kotlin plugin (K2 mode); not the Go plugin; `gokt` installed (`./gradlew :cli:installDist`), `go` and `dlv` on the PATH of the IDE, `java` (JAVA_HOME or PATH, else the IDE's runtime is used) |
| Gokotlin module | a `.kt` file below `<dir>/src/main/kotlin` with `<dir>/go.mod`, or an IntelliJ module named `ide-...` (ADR-0010); `GoktModules` |
| Platform | the local IntelliJ IDEA installation (`-PplatformPath=<dir>`, default the Toolbox install `~/.local/share/JetBrains/Toolbox/apps/intellij-idea`); without one the Ultimate `platformVersion` is downloaded |

```bash
./gradlew :cli:installDist                       # the gokt the plugin runs
./gradlew -p intellij-plugin test                # BasePlatformTestCase tests + scripted Delve tests (skipped without dlv / gokt)
./gradlew -p intellij-plugin buildPlugin         # build/distributions/gokotlin-intellij-plugin-0.1.0.zip
./gradlew -p intellij-plugin runIde              # sandbox IDE (needs a display)
```

Settings: Settings | Tools | gokotlin | `gokt executable`, `go executable`, `dlv executable` (application level; empty = detect, P-94). The field's placeholder shows what detection found (path and version); **Test** runs the typed path (else the detected one) with `--version` / `version` / `version`. Detection works for an IDE started from the desktop, whose PATH lacks the login shell's entries. First executable wins:
- `gokt`: the setting; PATH; `$GOKT_INSTALL_DIR`; `~/.local/bin` (`install.sh`); `$GOBIN`; `$GOPATH/bin` or `~/go/bin`; a checkout's `cli/build/install/gokt/bin/gokt-jvm` above the project (not for a directory without Gradle, P-683: a repository must not name the program that runs).
- `go`: the setting; PATH; `$GOROOT/bin`; `/usr/local/go/bin`, `/usr/lib/go/bin`, `/opt/homebrew/bin`, `/usr/local/bin` (Windows: `C:\Program Files\Go\bin`); `~/sdk/go*/bin`, mise (`~/.local/share/mise/installs/go/*/bin`) and asdf (`~/.asdf/installs/golang/*/go/bin`) installs, newest version first.
- `dlv` (Debug only): the setting; PATH; `$GOBIN`; `$(go env GOPATH)/bin` of the detected go; `~/go/bin`; mise installs.

A path in the setting is used as is (a wrong one is an error, no fallback). The launch runs the resolved `gokt` with the directories of the resolved `go` and `dlv` in front of its PATH; `JAVA_HOME` falls back to the IDE's runtime only for `gokt-jvm` (the native `gokt` finds or downloads its JDK). A missing tool gives one balloon with "Open Settings" and the same text in the Run window: the tool, the places searched and the fix (`install.sh` line, https://go.dev/dl/, `go install github.com/go-delve/delve/cmd/dlv@latest`). Run works without `dlv`. Run configuration type **gokotlin** (project directory with `go.mod`, program arguments); the `fun main` gutter icons create it. Known limits: ADR-0012 ("Limits"): the "Configure Kotlin in project" banner cannot be suppressed by the plugin (keep refusing it); the Kotlin plugin's own run marker may show beside ours; conditions, log points, method / exception breakpoints, step filters, renderers and Go-syntax evaluation are S8-11 (docs/debugging.md, "IntelliJ debugger", ADR-0027). The plugin also clears the module SDK of the `ide-*` / `stdlib` modules after each sync (S8-13, above).

### Manual verification (S8-09, verified by the user 2026-12-02 in IntelliJ IDEA 2026.2: all steps pass)

In a sandbox IDE: `./gradlew :cli:installDist` then `./gradlew -p intellij-plugin runIde` (start it from a shell that has the mise environment, so that `java`, `go` and `dlv` are on PATH).

1. In the sandbox IDE open the repository (File | Open, Gradle import) or, faster, the directory `tests/e2e/io_writer` alone (a `go.mod` next to `src/main/kotlin`: a gokotlin project). Do **not** click "Configure Kotlin in project".
2. Open `src/main/kotlin/Main.kt`. Expected: a green Run icon on `fun main` (line 17); the Kotlin plugin's own marker may also show: note it.
3. Click the gutter of line 20 (`fprintf(w, ...)`): a red breakpoint. Click the gutter of line 5 (a comment) or line 4: no breakpoint.
4. Debug on the `fun main` icon: the Debug window opens, the build output (`gokt debug`) shows in the console, then the program stops at line 20, highlighted.
5. Variables show `out` and `w` (Kotlin names). Frames show `main.main Main.kt:20`. Step Over (F8) moves to 21. Resume ends the program: the console shows `HELLO WORLD, 42`, `SECOND LINE`, `true`, `3`, `31`.
6. Set a breakpoint on line 22 while stopped at 20, Resume: stops at 22. Remove it, resume: runs to the end.
7. Run on the `fun main` icon: the Run window prints the same output and ends with exit code 0.
8. Settings | Tools | gokotlin is there. A `.kt` file in a plain Kotlin project (no `go.mod`) has the normal JVM breakpoint and no gokotlin Run icon.
9. Record the result in the S8-09 ticket and Q177 (breakpoint priority over the JVM type, duplicate run marker, banner).
