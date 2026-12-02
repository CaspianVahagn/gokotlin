# IntelliJ IDEA setup for gokotlin sources

How the IDE analyses `.kt` files that use the gokotlin stdlib (`package kotlin` from `stdlib/src`) and Go packages (`import go.fmt.fprintf`). Design and evidence: [ADR-0010](adr/0010-ide-analysis-model.md).

## Checklist (once per clone)

1. Toolchain: `mise install` (Temurin 25). In IntelliJ: Settings > Build Tools > Gradle > **Gradle JVM** = the Temurin 25 of mise (`~/.local/share/mise/installs/java/...`).
2. **Open the repository directory** (File > Open) and import it as a Gradle project. Do not open a sub-directory.
3. **Never click "Configure Kotlin in project"** (the banner that appears on files the IDE thinks are unconfigured). It edits the root `build.gradle.kts`: a second `kotlin("jvm") version ...` next to the catalog alias (duplicate plugin request, the build fails) and `jvmToolchain(8)`.
4. Write the stubs once: run the shared configuration **ideStubs** (or `./gradlew ideStubs`), then sync Gradle (elephant icon). Repeat after you add or change an `import go.<pkg>` line.
5. Wait for indexing; open `tests/e2e/io_writer/src/main/kotlin/Main.kt`.

## What resolves

| Source | Module | Resolves against |
|---|---|---|
| `stdlib/src/**` | `:stdlib` | itself (the only stdlib; bodyless declarations are suppressed per file) |
| `tests/e2e/<p>/src/main/kotlin`, `tests/cli/<p>/src/main/kotlin` | `:ide-e2e-<p>`, `:ide-cli-<p>` | `stdlib/src` + `<p>/build/gokt/bindings` (the `go.*` stubs) |
| `tests/golden/<case>/`, `tests/debug/<case>/` | `:ide-golden-<case>`, `:ide-debug-<case>` (one module per case, S8-04) | `stdlib/src` + the stubs of all cases under `build/gokt/ide/ide-golden/bindings` (`ide-debug`) |

Not available: gokotlin-specific diagnostics (an unsupported construct is only reported by `gokt build`), gutter run icons for `fun main`, automatic stub regeneration, debugging.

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

## Your own project

A user project is a Go module (`go.mod`) with sources in `src/main/kotlin` (spec 07, `gokt build`). To get IDE support for a project outside the repository, add it to the build: the IDE modules are the directories listed in `settings.gradle.kts` (`tests/e2e`, `tests/cli`); put or link the project below `tests/cli/<name>`, run `ideStubs`, sync, and use `-Pproject=tests/cli/<name>` in the run configuration. In a checkout the CLI is `cli/build/install/gokt/bin/gokt` (`./gradlew :cli:installDist`); `gokt stubs` writes the stubs of the current project without compiling it.

## Checking the setup without the IDE

`./gradlew -PideProbe :ide-e2e-io_writer:compileKotlin` runs the same K2 frontend with the same arguments through the Kotlin Gradle plugin. Zero lines starting `e: file:` means no unresolved reference or type error; the final `Class kotlin/ranges/ClosedRange is not found` stack trace is the JVM backend giving up on the stdlib sources and is expected. Add `:stdlib:compileKotlin` for the stdlib.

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
