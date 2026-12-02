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

Settings | Tools | gokotlin | `gokt executable`: leave it empty to use `cli/build/install/gokt/bin/gokt` of the checkout above the project, or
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

## Known limits

- Only line breakpoints. Conditions, logpoints, method and exception breakpoints, step filters, value renderers and expression evaluation
  come with S8-11.
- A gokotlin module is a `.kt` file below `<dir>/src/main/kotlin` with `<dir>/go.mod`, or an IntelliJ module named `ide-...` (Q178).
- gokotlin files show a "Project JDK is not defined" banner: their module has no SDK on purpose (S8-13); ignore it (Q189).
- The "Configure Kotlin in project" banner cannot be hidden by the plugin, and the Kotlin plugin's own Run icon may show next to ours (Q177).

## Module SDK of the analysis modules (S8-13, ADR-0014)

`GoktModuleSdk` sets the module SDK of the `ide-*` / `stdlib` Gradle modules to none after every Gradle import and at project startup, so K2 does not map `kotlin.String` / collections to `java.*`. Known limits: a sync briefly shows the JDK until the import finishes; the effect on K2 and the import hook are not covered by headless tests (`GoktModuleSdkTest` tests the SDK logic only).
