# 0011 · Debugging at `.kt` lines: `gokt debug` and what JetBrains IDEs can do without a plugin

## Status

Accepted for the command line (`gokt debug`, scripted test); the IDE answers were verified by the user in GoLand on 2026-12-02 (table below). Static evidence from the GoLand 2026.2.3 installation is recorded below; it decides the scope of S8-09.

## Date

2026-12-02

## Context

S8-08: debug a gokotlin program at its `.kt` lines from the command line and from an IDE. The generated Go carries `//line <abs>/Main.kt:N` directives (spec 02, Q3), so the DWARF line table that Delve reads names the `.kt` files and lines; the `.go` lines of statements that have a directive are not in the table any more.

## Decision

1. **`gokt build --debug`**: the same build with absolute `//line` paths (`Driver.compile(linePaths = ABSOLUTE)`, the `--line-paths=absolute` of the driver CLI), then `go build -gcflags=all=-N -l -o build/gokt/debug/<name> ./gen/cmd/<name>`; prints the binary path. These `gen/` files are machine specific (never committed; `gen/` is rewritten by every build, so `gokt run` returns to relative paths).
2. **`gokt debug [--listen host:port] [--break File.kt:line]... [-- args]`**: the debug build, then `dlv exec <binary> --headless --api-version=2 --accept-multiclient --listen <addr> -- args` (default `127.0.0.1:2345`; `:0` picks a port, it is read from Delve's `API server listening at:` line). `--break` is not a Delve option for a headless server, so `gokt` connects once to the JSON-RPC API and calls `RPCServer.CreateBreakpoint {file: <abs .kt>, line}` for each; the server keeps the breakpoints for every client that attaches later, and the program stays stopped at its entry until a client continues. `File.kt` is a path suffix of exactly one source (ambiguity is an error). `dlv` is found on `PATH`, then `$(go env GOPATH)/bin/dlv`.
3. **Scripted client test** (`cli/.../DebugTest.kt`, skipped without `dlv`): `Debugger.start` on `tests/e2e/io_writer` with `Main.kt:20`, a JSON-RPC client (`DelveClient`) sends `continue`, and asserts `currentThread.file == <abs>/src/main/kotlin/Main.kt` and `line == 20`, then `next` stops at 21, and a client-created breakpoint `{file: <abs .kt>, line: 22}` stops at 22.
4. **Inlined code** keeps the call-site line (docs/debugging.md): stepping into an inline function is not possible.
5. **`.run/`**: `gokt debug io_writer.run.xml` (Gradle `goktDebug`, breakpoint `Main.kt:20`) and `attach io_writer (Go Remote).run.xml` (type `GoRemoteDebugConfigurationType`, factory `Go Remote`, taken from the Go plugin's `GoRemoteDebugConfigurationType.TYPE_ID` / `FACTORY_ID`, host 127.0.0.1, port 2345). The attach XML was written from the class constants, not exported from an IDE: whether the `port`/`host` attributes are read exactly so is pending (without the Go plugin IntelliJ lists the file as an unknown type and leaves it alone). If it does not load, create the configuration in the dialog and export it.

## Amendment (P-298, GK-107, 2026-12-13): the relative form is relative to the Go file's directory

Go resolves a relative `//line` file against the directory of the Go file that holds it. The default (relative) form wrote the path relative to the project root, so a program's `gen/cmd/p/Main.go` with `//line src/main/kotlin/Main.kt:4:1` made traces name `/proj/gen/cmd/p/src/main/kotlin/Main.kt`, a file that does not exist. Decision, option (a): **the default `//line` path is relative to the directory of the Go file** (`../../../src/main/kotlin/Main.kt` for `gen/cmd/p/Main.go`; `Driver.compile` relativises from the target directory of each file, so a library package `gen/shop/dsl/` or any `PackageTarget.dir` gets its own `../` depth). It is machine independent and keeps build-machine paths out of the binary; its cost is a dependence on the output layout (a `gen/` tree moved away from the project stops resolving, and an exported tree, which is copied elsewhere, does not resolve either: unchanged from before, `--no-line` removes the directives).
- Option (b) (project-absolute as `gokt build --debug` writes) is kept for `--debug` / `gokt debug` only: Delve and IDEs want the absolute path for the source listing and for the JSON-RPC file match (`DebugTest`); it is not needed for breakpoint binding, which Delve does by suffix, so the normal build need not leak the machine's paths.
- A source outside the project root (a `module:` library fetched into the Go module cache) keeps its absolute path in both forms (documented before: its `//line` paths are absolute); `path:` libraries below the root are relative like the project's own files.
- Goldens: the golden runner compiles into a work directory but passes `lineBase = <case dir>` (`Driver.compile`), which says the Go files lie where the case is, so a flat case still reads `//line fib.kt:3:1` and the text does not depend on where `build/golden` is. A case with Kotlin packages gets the `../` of its package directory.
- Evidence: the e2e case `tests/e2e/line_paths` prints `stackTraceToString()`, ends with an uncaught exception, and ends with a Go division by zero; its Go test requires that every `.kt` path in the three outputs exists (it fails with the old form).

## Evidence (Delve side, reproducible)

- Delve 1.27.2 (and GoLand's bundled Delve 1.27.0, `plugins/go-plugin/lib/dlv/linux/dlv`): `break Main.kt:20` on the debug binary resolves to `main.main() ./src/main/kotlin/Main.kt:20`; the stop prints the `.kt` source listing with `=>` at line 20; the stack frame is `./src/main/kotlin/Main.kt:20`; the JSON-RPC state reports the absolute path `/…/src/main/kotlin/Main.kt` (`DebugTest`), which an IDE can open.
- `break <abs>/gen/cmd/io_writer/Main.go:40` and `break Main.go:41` (lines of the generated Go) answer `location … not found`: with `//line` directives the Go file's lines are not in the line table. So a breakpoint placed in the **generated `.go`** file never hits; only `.kt` positions exist for Delve.

## Spike answers (GoLand, verified by the user 2026-12-02; IntelliJ Ultimate + Go plugin uses the same Go plugin)

Questions and what the installed plugin (GoLand 2026.2.3, build 262.10968.67; the Go plugin of IntelliJ is the same code) shows by static inspection of `intellij.go.impl.jar`:

| # | Question | Evidence so far | Answer |
|---|---|---|---|
| 1 | Does a stop at a Delve breakpoint (`gokt debug --break Main.kt:20`, then a "Go Remote" attach and Resume) open and highlight the `.kt` line? | Delve reports the absolute `.kt` path (above); the debug process maps frames to `VirtualFile`s by path; the file exists on disk. `DlvErrorBreakpointType` uses `getDebuggerPath(file)` and the message "no debug information for file", i.e. paths are compared as given by Delve | **yes** (GoLand, user 2026-12-02): the `.kt` line opens and is highlighted |
| 2 | Can a breakpoint be placed by clicking in a `.kt` file and is it sent to Delve? | `DlvBreakpointType` is an `XLineBreakpointType` whose `canPutAt` accepts only files whose PSI language is `GoLanguage` (`LanguageUtil.getLanguageForPsi(project, file) == GoLanguage.INSTANCE`) and checks tokens with `GoParserDefinition`. A `.kt` file is Kotlin (IntelliJ) or plain text (GoLand), never `GoLanguage`, and the Go plugin has no extension point for other languages. A click in a `.kt` file therefore creates no Delve breakpoint (IntelliJ's Kotlin plugin offers its JVM breakpoint type there, which a Go attach ignores). A click in the generated `.go` creates one that Delve rejects (above) | **no** (GoLand, user 2026-12-02): gutter clicks create no working breakpoint; only `--break` breakpoints stop. S8-09 needs its own breakpoint type |
| 3 | Do step over/into, locals, watches, frames work with `.kt` positions? | Stepping and locals are Delve-side and were checked by CLI and by the JSON-RPC test (`next` from 20 to 21, `locals` shows Kotlin names, frames show `Main.kt:20`); the IDE side only displays what Delve returns. Expression evaluation uses Go syntax, not Kotlin | **yes** for locals and frames (GoLand, user 2026-12-02); watches in Go syntax (not checked) |

Consequence for S8-09: breakpoints set by `--break` (or by a plugin) work; clicking in `.kt` needs the IntelliJ plugin of S8-09 with its own `XLineBreakpointType` for Kotlin files in gokotlin modules that forwards `file:line` to Delve (the same `CreateBreakpoint` call `gokt debug` makes). Until then the workflow is `gokt debug --break Main.kt:20` + "Go Remote" attach.

### Manual steps for the user

1. `./gradlew :cli:installDist`; start `./gradlew goktDebug -Pproject=tests/e2e/io_writer -Pbreak=Main.kt:20` (or the shared run configuration "gokt debug io_writer"). Wait for `Delve listens on 127.0.0.1:2345`.
2. GoLand: open the repository; Run | Edit Configurations | + | Go Remote, host `127.0.0.1`, port `2345` (or use the shared "attach io_writer (Go Remote)" and note whether it loaded). Debug it. Resume (F9).
   - Q1: does the editor open `tests/e2e/io_writer/src/main/kotlin/Main.kt` with line 20 highlighted? Is the Frames list `main.main Main.kt:20`? Screenshot.
   - Q3: Step Over (F8): does it move to 21? Variables show `out`, `w`? Add a watch `w`, `out.Len()` (Go syntax).
   - Q2: click the gutter of line 22 in `Main.kt` before resuming: does a red breakpoint appear, and does the program stop there? Click in the generated `gen/cmd/io_writer/Main.go` line 40: is the breakpoint marked invalid?
3. Repeat in IntelliJ Ultimate with the Go plugin (Settings | Plugins | Go): same steps, note whether the Kotlin plugin offers its own breakpoint at the `.kt` gutter (JVM line breakpoint) and what happens on resume.
4. Record the answers in the table above (replace "pending") and in Q175.

## Consequences

- `gokt build` stays unchanged for committed output (relative paths); `--debug` is the only way to absolute paths from the CLI.
- VS Code and the terminal work end to end; JetBrains IDEs attach and show `.kt` stops, with breakpoints set up front (`--break`) until S8-09.
- The attach configuration XML and the three spike answers need a person at an IDE.
