# IntelliJ IDEA setup for gokotlin sources

How the IDE analyses `.kt` files that use the gokotlin stdlib (`package kotlin` from `stdlib/src`) and Go packages (`import go.fmt.fprintf`). Design and evidence: [ADR-0010](adr/0010-ide-analysis-model.md).

## Checklist (once per clone)

1. Toolchain: `mise install` (Temurin 25). In IntelliJ: Settings > Build Tools > Gradle > **Gradle JVM** = the Temurin 25 of mise (`~/.local/share/mise/installs/java/...`).
2. **Open the repository directory** (File > Open) and import it as a Gradle project. Do not open a sub-directory.
3. **Never click "Configure Kotlin in project"** (the banner that appears on files the IDE thinks are unconfigured). It edits the root `build.gradle.kts`: a second `kotlin("jvm") version ...` next to the catalog alias (duplicate plugin request, the build fails) and `jvmToolchain(8)`.
4. Write the stubs once: run the shared configuration **ideStubs** (or `./gradlew ideStubs`), then sync Gradle (elephant icon). Repeat after you add or change an `import go.<pkg>` line. The same run writes the compiler-shipped extension sources (P-98: `import gokotlin.http.*`) to `<bindings>/gokotlin-ext/`, so they resolve like the `go.*` stubs; repeat it after adding or removing such an import.
5. Wait for indexing; open `tests/e2e/io_writer/src/main/kotlin/Main.kt`.

## What resolves

| Source | Module | Resolves against |
|---|---|---|
| `stdlib/src/**` | `:stdlib` | itself (the only stdlib; bodyless declarations are suppressed per file) |
| `tests/e2e/<p>/src/main/kotlin`, `tests/cli/<p>/src/main/kotlin` | `:ide-e2e-<p>`, `:ide-cli-<p>` | `stdlib/src` + `<p>/build/gokt/bindings` (the `go.*` stubs) |
| `tests/golden/<case>/`, `tests/debug/<case>/` | `:ide-golden-<case>`, `:ide-debug-<case>` (one module per case, S8-04) | `stdlib/src` + the stubs of all cases under `build/gokt/ide/ide-golden/bindings` (`ide-debug`) |

Not available without the gokotlin plugin (below): gutter run icons for `fun main`, breakpoints that stop the Go program. Not available at all: gokotlin-specific diagnostics (an unsupported construct is only reported by `gokt build`), automatic stub regeneration.

Known limits:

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
| `goktStubs` | `gokt bind` (alias `gokt stubs`, which the task calls): writes the `go.*` stubs to `build/gokt/bindings`, a source root of the analysis. Run it once, sync Gradle, and after changing an `import go.*` (a sync does not run tasks, Q223) |
| `goktBuild` | `gokt build`: Kotlin to Go below `gen/`. Up to date when no input changed (P-48), and a cacheable task of the Gradle build cache; `goktStubs` too. `goktRun` and `goktDebug` never are. `goktBuild` and `goktStubs` run in a warm compiler process that the Gradle daemon keeps between builds (P-49, below) |
| `goktRun` | `gokt run`; program arguments `--args="a b"` |
| `goktTest` | `gokt test` (P-45): compiles `src/test/kotlin` with the sources (in the warm process, as `goktBuild`) and runs `go test ./...`; flags `--args="-run TestX -v"`; never up to date. The IDE analysis includes the test directory (`test` of `gokt.yaml`) |
| `goktApiDump` | `gokt api-dump` (P-82): builds in export mode and writes the exported Go surface to `api.txt` (`gokotlin { apiFile }`); up to date and cacheable like `goktBuild` |
| `goktApiCheck` | `gokt api-check`: fails with the `-` / `+` lines when the surface differs from `api.txt`; `--strict` (or `gokotlin { apiStrict = true }`) also fails for an addition. Part of `check` when `api.txt` exists; up to date while sources and `api.txt` are unchanged |
| `goktExport`, `goktExportCheck` | `gokt export --out <exportDir>` and `gokt export --check`: the library as a self-contained Go module tree (`gokotlin { exportDir }`, default `build/gokt/module`; point it into a repository to commit the tree; `--no-line` / `exportNoLine`). `goktExport` twice is byte-identical; the check fails when the tree is stale |
| `goktDebug` | `gokt debug`: headless Delve; `--break=Main.kt:5 --listen=127.0.0.1:2345`; needs `dlv` on PATH |
| `goktBind`, `goktApiTool`, `goktStdlib` | build `gokt-bind` and `gokt-api` (`go build ./cmd/gokt-api` in `bindDir`, else `go install ...bind/cmd/gokt-api@<version>`; both land in `build/gokt/bin`, the tasks above pass it as `GOKT_API`), extract the gokotlin stdlib sources to `build/gokt/stdlib`. `gokt-bind` itself: `go install ...bind@<version>`, or `go build` in `gokotlin { bindDir }` |

What it needs: Gradle on **JDK 25** (the compiler runs in it, Q225); `go` (and `dlv` for `goktDebug`) on the `PATH` of the Gradle process (the plugin names the missing tool and what to install); the Kotlin Gradle plugin 2.4.21 (the gokotlin plugin applies it; any other version is refused with a message). Compile tasks are disabled as in the repository modules; `./gradlew -PideProbe compileKotlin` is the probe below. The project settings (`source`, `bind.transitive`, `bind.extra`) are in `gokt.yaml` next to `go.mod`, read by the CLI and by the tasks alike (`docs/dialect.md`, project layout); the analysis' source root follows `source`. `gokotlin { }` keeps the Gradle values: `version`, `goktHome`, `bindDir`, `stubsDir`, `stdlibDir`, `addStubs`, `addStdlib`, `runTasks` (all with defaults) and `sourceDir`, which is only a view of `source` (set it for a module without `go.mod`; with a `go.mod` a different value fails the tasks). The analysis reads the stdlib from the extracted copy `build/gokt/stdlib` (Go-to-declaration opens it, Q227).

**Warm compiler (P-49, ADR-0032).** `goktBuild`, `goktStubs` and the api / export tasks do not start a JVM per task: the plugin keeps one compiler JVM per toolchain class path for the life of the Gradle daemon and sends it one build after the other (`./gradlew goktBuild` of a hello world after an edit: 5.9 s with a JVM per task, 1.6 s with the warm process, `scripts/bench-gradle-worker.sh`). It is a child of the Gradle daemon (a pipe, no socket or port), takes the project directory and the environment of every build from the task (`GOKT_BIND`, `GOFLAGS`, `PATH`, ... are the ones of that build), builds one project at a time, ends when the Gradle daemon ends or after 15 idle minutes, and is replaced after 200 builds or when its heap stays above 60 % after a collection. If it cannot start or dies, the task runs `gokt` in a JVM of its own as before. Switch it off with `-Pgokotlin.worker=false` (or `gokotlin { worker = false }`); `-Pgokotlin.worker.maxHeap=2g`, `-Pgokotlin.worker.restartAfter=200`, `-Pgokotlin.worker.idleMinutes=15` tune it; `./gradlew --info goktBuild` logs the process id and the request number (`gokt warm compiler pid 4711: request 3`). `goktRun` and `goktDebug` always start a process of their own (they run a program on the terminal). Gradle's own Worker API is not used: its processes end with the build session.

Module SDK (P-97, Q224): the IntelliJ plugin sets the module SDK of a gokotlin project's modules (`<project>`, `<project>.main`, `<project>.test`: a directory with `gokt.yaml`, or `go.mod` next to `src/main/kotlin`) to none after every sync and at project open, as for this repository's `ide-*` modules; with the Gradle JDK there, `String` / collections would get the members of `java.*` (false red: unresolved `isEmpty`, `contains` / `!in`, `withIndex` destructured as `Char`). Without the plugin: Project Structure > Modules > `<project>.main` > Module SDK = `<No SDK>` after each sync.

Without the Gradle plugin the old way still works inside this repository: modules for `tests/e2e`, `tests/cli` are listed in `settings.gradle.kts` (the repository applies the plugin to them); put or link a project below `tests/cli/<name>`, run `ideStubs`, sync, and use `-Pproject=tests/cli/<name>` in the run configuration. `gokt stubs` writes the stubs of the current project without compiling it.

### Manual verification of the sample in IntelliJ (pending user verification, S8-06)

The TestKit sample (`tests/plugin/sample`, Gradle side, see the Completion note of S8-06) cannot show the IDE. Reproduce with a scaffold from this checkout:

1. `./gradlew :cli:installDist`, then `cli/build/install/gokt/bin/gokt-jvm init /tmp/gk-sample --local-rt $PWD/rt` (needs `java` and `go` on PATH).
2. IntelliJ: File | Open `/tmp/gk-sample`, import as a Gradle project with the Gradle JVM = Temurin 25. Do not click "Configure Kotlin in project".
3. Run the shared configuration **goktRun** (or `./gradlew goktRun` in `/tmp/gk-sample`): `HELLO, GOKOTLIN`. Run **goktStubs** once and sync Gradle.
4. Project Structure | Modules: `gk-sample.main` shows Module SDK `<No SDK>` (the plugin clears it, P-97); `listOf(1).isEmpty()` and `1 !in listOf(2)` show no red.
5. Open `src/main/kotlin/Main.kt`: no red code; Ctrl+click `toUpper` opens `build/gokt/bindings/go/strings.kt`; Ctrl+click `println` opens a file below `build/gokt/stdlib/kotlin/`. Put `val x: Int = "x"` at the end: the error shows. Undo.
6. Record the result (and whether step 4 was needed) in the S8-06 ticket and Q224.

## Checking the setup without the IDE

`./gradlew -PideProbe :ide-e2e-io_writer:compileKotlin` runs the same K2 frontend with the same arguments through the Kotlin Gradle plugin. Zero lines starting `e: file:` means no unresolved reference or type error; the final `Class kotlin/ranges/ClosedRange is not found` stack trace is the JVM backend giving up on the stdlib sources and is expected. Add `:stdlib:compileKotlin` for the stdlib.

## The IDE-analysis modules have no JDK (S8-13, ADR-0014)

IntelliJ ignores `-no-jdk`; with the toolchain JDK as module SDK K2 maps `kotlin.String` / collections to `java.lang` / `java.util` (false errors in `stdlib/src/kotlin/String.kt`, `isEmpty` unresolved). The probe above cannot see this (it honours `-no-jdk`). The gokotlin plugin (below) therefore sets the module SDK of the `ide-*` and `stdlib` modules to none after every Gradle sync and at project open. Without the plugin: Project Structure | Modules | the `ide-*` / `stdlib` modules | Dependencies | Module SDK = `<No SDK>`; a Gradle sync resets it.

Manual check (verified by the user 2026-12-02: errors gone, S8-13), IntelliJ IDEA 2026.2.3 with the plugin installed, after a Gradle sync:

1. `stdlib/src/kotlin/String.kt` and `tests/e2e/gin_sqlite/src/main/kotlin/app/web/Handlers.kt` show no errors.
2. `"x"[0]` has type `Byte`; Ctrl+click on `isEmpty` in `Handlers.kt` opens `stdlib/src/kotlin/String.kt`.
3. Project Structure | Modules: the `ide-*` / `stdlib` modules show Module SDK `<No SDK>` (also after a second sync).
4. `stdlib/src/kotlin/collections/Aggregates.kt` has no `iterator()` ambiguity.
5. Record the result in the S8-13 ticket and Q187.

Side effect: gokotlin files show IntelliJ's "Project JDK is not defined / Setup SDK" banner, because their module has no SDK on purpose. Ignore it and do not click "Setup SDK" (Q189).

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
| Supported IDE builds | `sinceBuild` **262**, `untilBuild` **262.\*** (IntelliJ IDEA 2026.2.x; tested on IU-262.10968.63). Change both in `intellij-plugin/gradle.properties` when you test another release |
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
- `gokt`: the setting; PATH; `$GOKT_INSTALL_DIR`; `~/.local/bin` (`install.sh`); `$GOBIN`; `$GOPATH/bin` or `~/go/bin`; a checkout's `cli/build/install/gokt/bin/gokt-jvm` above the project.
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
