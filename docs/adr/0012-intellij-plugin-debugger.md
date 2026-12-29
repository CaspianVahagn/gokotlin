# 0012 · IntelliJ plugin: an own Delve client and debug process, not the Go plugin's `DlvDebugProcess`

## Status

Accepted (S8-09). The scripted tests are green; the GUI checks are pending user verification (docs/ide.md).

## Date

2026-12-02

## Context

S8-09 needs gutter breakpoints in `.kt` files that stop a running Go program, Run / Debug on `fun main`, and a base on which S8-11 (conditions, log points, method and exception breakpoints, step filters, renderers) can be built. ADR-0011 showed that Delve itself handles `.kt` positions (`//line`), and that the Go plugin attaches and displays `.kt` stops but its breakpoint type ignores `.kt` files. The open design question was: reuse the Go plugin's debugger, or write the client ourselves.

## Decision

1. **An own small `XDebugProcess` over Delve's JSON-RPC v2** (`GoktDebugProcess`, `DelveSession`, `DelveClient` in `intellij-plugin/`). No dependency on the Go plugin. The client is a **copy extended** from the one in `cli/.../Debug.kt` (`DelveClient`, `findDlv`'s protocol facts), not a dependency on `:cli`: `:cli` pulls the Kotlin compiler into the plugin classpath, and the plugin needs concurrent calls (halt while `continue` waits) and real JSON parsing (Gson of the platform) that the CLI's line-oriented client does not have.
2. **Own breakpoint type** `GoktLineBreakpointType` (`XLineBreakpointType`, id `gokotlin-line`): `canPutAt` only for `.kt` files of gokotlin modules and lines that can hold code. It has priority 1000: when several types accept a line (the Kotlin plugin's JVM line breakpoint does too), the platform uses the one with the highest `getPriority()`. This is how the JVM breakpoint is "suppressed" in gokotlin modules; there is no API to remove the other type (see Limits).
3. **Gokotlin module detection** (`GoktModules`, the one place): a `.kt` file below `<dir>/src/main/kotlin` with `<dir>/go.mod` (spec 07), or a file in an IntelliJ module whose name has a segment `ide-...` (the `:ide-*` Gradle modules of ADR-0010, which the golden/debug cases need as they have no `go.mod`). The Kotlin compiler arguments (`-Xstdlib-compilation`, `-no-jdk`) are not read: no stable API. S8-06's Gradle-plugin model replaces this later (owner decision 2026-12-02, S8-06 is not a dependency).
4. **Session protocol.** `gokt debug --listen 127.0.0.1:0` (no `--break`), read Delve's `API server listening at:` line, connect, register the editor's breakpoints (`RPCServer.CreateBreakpoint {file: <abs .kt>, line}`), then `continue` from `sessionInitialized`. A breakpoint change while the target runs is `halt`, apply, `continue` (`DelveSession.edit`); a halt that coincides with a real stop (breakpoint hit, exit) does not continue. Stepping is `RPCServer.Command` `next` / `step` / `stepOut`; frames `RPCServer.Stacktrace`; variables `ListFunctionArgs` + `ListLocalVars` shown as Delve reports them (S8-11 adds renderers).
5. **Plugin project**: `intellij-plugin/`, a standalone Gradle build (own `settings.gradle.kts`, IntelliJ Platform Gradle Plugin 2.20.1, Kotlin plugin 2.5.0 for the plugin code only), run with the root wrapper: `./gradlew -p intellij-plugin test buildPlugin`. The root `check` does not include it. The platform is the local IntelliJ IDEA installation (`local(...)`, default `~/.local/share/JetBrains/Toolbox/apps/intellij-idea`, `-PplatformPath=` to change; without one the Ultimate `platformVersion` is downloaded). `sinceBuild` 262, `untilBuild` 263.* (`intellij-plugin/gradle.properties`; tested on 2026.2.x).
6. **Run configuration "gokotlin"** (project directory + program arguments), producer and gutter icon on a top-level `fun main` of a gokotlin project; Run = `gokt run`, Debug = the session above. The `gokt` launcher is the setting Tools | gokotlin, default `cli/build/install/gokt/bin/gokt` of the checkout above the project, else `gokt` on PATH.

## Evidence for rejecting the Go plugin's debugger

GoLand 2026.2.3 (`plugins/go-plugin/lib/intellij.go.impl.jar`, the Go plugin of IntelliJ is the same code):

- `com.goide.dlv.breakpoint.DlvBreakpointType` is `final`, has a private constructor and its `canPutAt` compares the PSI language with `GoLanguage.INSTANCE` (bytecode `getstatic com/goide/GoLanguage.INSTANCE` in `canPutAt`). The only debugger extension point of the plugin is `com.goide.dlv.positionConverterFactory` (`DlvPositionConverterFactory`): it translates positions of Go files (remote path mapping), it does not choose which files accept breakpoints. So `.kt` breakpoints cannot be injected by extension.
- The Go plugin needs IntelliJ **Ultimate** plus the Go plugin installed; an own client works on any 2026.2 IDE with the Kotlin plugin.
- S8-11 needs breakpoint kinds, step filters and value renderers of our own. They would have to be forced into `DlvDebugProcess` (final classes, no extension points for them), while an own `XDebugProcess` is the documented platform API for exactly this.
- Cost accepted: we re-implement what the Go plugin already offers (frames, locals tree, goroutine list, Go-syntax evaluation). S8-09 covers frames and locals; the rest stays with S8-11.

## Limits (recorded, GUI-dependent)

- **"Configure Kotlin in project"**: the notification is the Kotlin plugin's `KotlinSetupEnvironmentNotificationProvider`; it is suppressed only through `KotlinNotConfiguredSuppressedModulesState.suppressConfiguration`, which is module-internal (mangled name) and not public API. The plugin does not touch it. Keep refusing the action (docs/ide.md checklist 3). Q177.
- The Kotlin plugin's own **Run marker** for `fun main` in a JVM-looking module may show beside ours; it cannot be removed by an extension. Pending the GUI check.
- Expression evaluation and watches are not offered (no evaluator): S8-11 (Go syntax).
- The Delve process is killed with the session (`Detach` with `Kill`, and the process handler of `gokt debug`).

## Consequences

- One IDE, no Go plugin, no `--break` flags. Breakpoints added while the program runs work.
- The plugin has a maintenance cost per IDE release (S8-05): the tested range is a single release.
- `intellij-plugin/` is outside the root build: `./gradlew check` and CI-less gate are unchanged, the plugin has its own `test` and `buildPlugin`.
