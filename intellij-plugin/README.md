# gokotlin IntelliJ plugin

Gutter breakpoints in gokotlin `.kt` files that stop the running Go program, plus Run and Debug icons on `fun main`. The plugin talks to Delve itself and does not need the Go plugin (ADR-0012). It is not on the JetBrains Marketplace yet: build it from this repository and install the zip from disk.

Full reference (settings, detection rules, limits): `docs/ide.md`, section "IntelliJ plugin".

## Requirements

| What | Version / note |
|---|---|
| IntelliJ IDEA | 2026.2.x (builds `262.*`), Community or Ultimate. Other releases refuse the plugin |
| Kotlin plugin | the bundled one, K2 mode (the default) |
| `gokt` | built from this checkout: `./gradlew :cli:installDist` |
| `go`, `dlv` | the IDE process must find them, see "PATH" below |
| `java` | for `gokt`; `JAVA_HOME` or `PATH`, else the IDE's own runtime is used |

## Build

From the repository root (with mise, see `CLAUDE.md`):

```bash
mise exec -- ./gradlew :cli:installDist                 # the gokt the plugin runs
mise exec -- ./gradlew -p intellij-plugin buildPlugin   # -> intellij-plugin/build/distributions/gokotlin-intellij-plugin-0.1.0.zip
```

The build compiles against the local IntelliJ installation (`~/.local/share/JetBrains/Toolbox/apps/intellij-idea`). Use another one with
`-PplatformPath=/path/to/idea`.

## Install from disk

1. IntelliJ IDEA: Settings | Plugins | gear icon | **Install Plugin from Disk...**
2. Choose `intellij-plugin/build/distributions/gokotlin-intellij-plugin-0.1.0.zip` (the zip itself, do not unpack it).
3. Restart the IDE when asked.
4. Check: Settings | Plugins | Installed lists **gokotlin**, and Settings | Tools | **gokotlin** exists.

Update: rebuild, then install the new zip the same way (it replaces the old version). Remove: Settings | Plugins | Installed | gokotlin | Uninstall.

To try it without touching your own IDE, start a sandbox instead: `mise exec -- ./gradlew -p intellij-plugin runIde`.

## PATH

`gokt debug` runs `go build` and `dlv`. `gokt` looks for `dlv` on `PATH`, then in `$(go env GOPATH)/bin` (where
`go install github.com/go-delve/delve/cmd/dlv@latest` puts it), so only `go` must be on the IDE's PATH. A system Go (`/usr/bin/go`) is enough.

If `go` comes from mise only, an IDE started from the desktop or Toolbox does not see it. Start the IDE from a shell with mise active
instead, e.g. `mise exec -- ~/.local/share/JetBrains/Toolbox/apps/intellij-idea/bin/idea.sh`.

Settings | Tools | gokotlin | `gokt executable`: leave it empty to use `cli/build/install/gokt/bin/gokt-jvm` of the checkout above the project, or
`gokt` on PATH. Set it when the project is not inside this repository.

## Try it

1. Open `tests/e2e/io_writer` (or the whole repository). Do **not** click "Configure Kotlin in project".
2. Open `src/main/kotlin/Main.kt`, click the gutter of line 20: a red breakpoint.
3. Click the Debug icon on `fun main`: the console shows the `gokt debug` build, then the program stops at line 20. Variables show `out` and
   `w`; F8 steps to 21.
4. The Run icon on `fun main` runs `gokt run` and prints the program output.

The checklist with the expected output is in `docs/ide.md`, "Manual verification (pending user verification, S8-09)". Please write what you
find (also: which breakpoint type the gutter picked, a second Run icon from the Kotlin plugin, the "Configure Kotlin" banner) into the S8-09
ticket or tell the agent, so S8-09 can close.

## Try the debugger (S8-11, pending user verification)

The program of the checks is `tests/debug/debugger_tour/debugger_tour.kt` (a single golden/debug case, no `go.mod`), so make a project of it first:

```bash
REPO=$(pwd)                                   # the repository root
mkdir -p /tmp/tour/src/main/kotlin && cp tests/debug/debugger_tour/debugger_tour.kt /tmp/tour/src/main/kotlin/
printf 'module example.com/tour\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => %s/rt\n' "$REPO" > /tmp/tour/go.mod
mise exec -- ./gradlew :cli:installDist
mise exec -- ./gradlew -p intellij-plugin runIde      # the sandbox IDE: open /tmp/tour
```

The line numbers in the checks are those of that file. The steps and what to see are in the completion note of
`tickets/done/S8-11-intellij-debugger-full.md`.

## Known limits

- Conditions, log expressions and expression evaluation are Go syntax over the generated names, not Kotlin (ADR-0027, Q244). Log points stop and
  continue at each hit (Q241). "Caught only" exception breakpoints are "thrown" (Q240). Method breakpoints match by name (Q245). All of
  this is listed in `docs/debugging.md`, "IntelliJ debugger".
- A gokotlin module is a `.kt` file below `<dir>/src/main/kotlin` with `<dir>/go.mod`, or an IntelliJ module named `ide-...` (Q178).
- gokotlin modules get the plugin's empty `gokotlin` SDK, not a JDK (S8-13, P-223). Without the plugin they need `<No SDK>`, and then the Kotlin plugin
  shows its "Project JDK is not defined / Setup SDK" banner on their files (Q189, workaround in `docs/ide.md`). Disabling the plugin leaves
  modules that name an SDK type IntelliJ no longer knows: set them to `<No SDK>`.
- The "Configure Kotlin in project" banner cannot be hidden by the plugin, and the Kotlin plugin's own Run icon may show next to ours (Q177).

## Module SDK of the analysis modules (S8-13, ADR-0014)

`GoktModuleSdk` sets the module SDK of the `ide-*` / `stdlib` Gradle modules (and of a gokotlin project's modules, P-97) to the `gokotlin` SDK
after every Gradle import and at project startup, so K2 does not map `kotlin.String` / collections to `java.*`. `GoktSdkType` (P-223,
registered as `<sdkType>`) is an SDK type with no home and no roots, not a `JavaSdkType`, and not creatable by hand; `GoktSdk.getOrCreate`
adds one SDK of it to the SDK table (of the project's environment) in the same write action as the single `multiCommit` of all modules, and
reuses it across runs and projects. A non-null SDK keeps the Kotlin plugin's "Setup SDK" banner away (`KotlinSetupEnvironmentNotificationProvider`
shows it for a JVM module whose SDK is `null`). Known limits: a sync briefly shows the JDK until the import finishes; the import hook in a real
Gradle sync and the S8-13 errors under `-Xstdlib-compilation` are not covered by headless tests. `GoktModuleSdkTest` covers the SDK logic, the
banner provider on a `.kt` file (control: it shows with `null`), and that K2 (Analysis API) finds no `java.lang` / `java.util` class in such a
module (control: it does with the JDK).
