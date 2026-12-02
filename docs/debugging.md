# Debugging generated Go at the Kotlin source

The generated `.go` carries `//line file.kt:line:col` directives (spec 02#line-emission), so panics, stack traces and Delve refer to `.kt` files and lines. Directives are written at column 1 and only where the Go line stops mapping to the Kotlin line.

## Path form (Q3)

- Default: paths relative to the compile root (`--line-paths=relative`), forward slashes. Goldens are machine independent. Delve sets breakpoints by `fib.kt:3`, shows frames as `./fib.kt:3`, and cannot list the source (the `.kt` is not next to the `.go`).
- `gokotlin-driver compile … --line-paths=absolute`, or `gokt build --debug` / `gokt debug` for a project: absolute paths for IDE sessions, full source listing in Delve. Not used for committed goldens.
- Go panic traces print `<go file dir>/fib.kt:<line>` for relative paths; tests only match `fib.kt:<line>`.

## Inlined code (S2-01)

Statements that come from an inlined function body (stdlib `let`, `repeat`, a user `inline fun`) carry the `//line` of the **call site**,
not of the inline function's body, so Delve steps over an inlined call as over one statement. The Kotlin/JVM debugger steps into the
inline body; mapping to the call is the POC simplification. Lambdas written at the call site keep their own lines.

## Delve CLI

```bash
go build -gcflags='all=-N -l' -o app .        # no optimisation/inlining, so every line is steppable
dlv exec ./app
(dlv) break fib.kt:3
(dlv) continue
(dlv) args        # function arguments (n)
(dlv) next
(dlv) locals      # variables in scope (args are not repeated here)
(dlv) stack
```

Scripted (what `tests/debug` does): `dlv exec ./app --init script.dlv --allow-non-terminal-interactive=true`, the script ends with `exit`. `dlv` is looked up on `PATH`, then `$(go env GOPATH)/bin/dlv`; without it the debug stage is reported as SKIP.

Go 1.27 `X:nodwarf5` (DWARF 4) was checked with Delve 1.27.2: no problems (Q9).

## `gokt debug` (S8-08)

```bash
gokt build --debug                                   # absolute //line paths + go build -gcflags='all=-N -l' -o build/gokt/debug/<name>; prints the binary
gokt debug --break Main.kt:20 [--break Other.kt:7] [--listen 127.0.0.1:2345] [-- program args]
```

`gokt debug` does the debug build, starts `dlv exec <binary> --headless --api-version=2 --accept-multiclient --listen <addr>`, sets the `--break` breakpoints through Delve's API (`File.kt` is a path suffix of exactly one source; the server keeps them for every client) and prints how to attach. The program stays stopped at its entry until a client continues. Then:

- terminal: `dlv connect 127.0.0.1:2345` then `continue`; the stop is `main.main() ./src/main/kotlin/Main.kt:20` with the Kotlin source listing, `locals` / `args` / `stack` show Kotlin names and `.kt` frames;
- GoLand, IntelliJ + Go plugin: a "Go Remote" configuration (host, port); shared `.run/attach io_writer (Go Remote).run.xml`, started after `./gradlew goktDebug -Pproject=tests/e2e/io_writer -Pbreak=Main.kt:20` (`.run/gokt debug io_writer.run.xml`). **Status (ADR-0011, pending user verification):** a stop at a `--break` breakpoint is expected to open the `.kt` line; clicking in a `.kt` file does **not** create a Delve breakpoint (the Go plugin's breakpoint type accepts Go files only) and a breakpoint in the generated `.go` is rejected by Delve (the line table maps to `.kt`), so use `--break` there, or the IntelliJ plugin of S8-09 (next bullet);
- IntelliJ with the gokotlin plugin (`intellij-plugin/`, ADR-0012, docs/ide.md "IntelliJ plugin"): gutter breakpoints in `.kt` files and Debug on `fun main` need no `--break`, no Go plugin and no manual attach. The plugin runs `gokt debug --listen 127.0.0.1:0`, reads the port, attaches its own Delve client (JSON-RPC) and sends each breakpoint as `CreateBreakpoint {file: <abs .kt>, line}`, also while the program runs (halt, set, continue). Step over / into / out, frames and locals work; conditions, log points, renderers and step filters are S8-11 (GUI checks pending user verification);
- VS Code: see below.

`dlv` is looked up on `PATH`, then `$(go env GOPATH)/bin/dlv`; without it `gokt debug` says so and the scripted test is skipped. Inlined code maps to its call site (above): you cannot step into an inline function. Debug builds write `gen/` with absolute paths: do not commit it; `gokt run` / `gokt build` rewrite it with relative paths.

## VS Code

With the Go extension set `"debug.allowBreakpointsEverywhere": true` so that breakpoints can be placed in `.kt` files (VS Code sends `file:line` to Delve, which resolves it through the `//line` directives). Templates for `.vscode/launch.json` and `tasks.json` (the program of the project root, `gen/cmd/<name>`):

```jsonc
// .vscode/launch.json
{
  "version": "0.2.0",
  "configurations": [
    {
      // gokt debug --break Main.kt:20 is running in a terminal
      "name": "gokt: attach",
      "type": "go", "request": "attach", "mode": "remote",
      "host": "127.0.0.1", "port": 2345
    },
    {
      // VS Code builds and runs the generated program itself; the task writes absolute //line paths first
      "name": "gokt: launch",
      "type": "go", "request": "launch", "mode": "debug",
      "program": "${workspaceFolder}/gen/cmd/<name>",
      "buildFlags": "-gcflags=all=-N -l",
      "preLaunchTask": "gokt: build --debug"
    }
  ]
}
```

```jsonc
// .vscode/tasks.json
{
  "version": "2.0.0",
  "tasks": [
    { "label": "gokt: build --debug", "type": "shell", "command": "gokt build --debug", "problemMatcher": [] }
  ]
}
```

## Debug test cases (`tests/debug/`)

A case is the directory `tests/debug/<name>/` with `<name>.kt` (+ `.out`, optional `.panic`, `.go`) as in `tests/golden`. A `*.dlv` script with `*.dlv.expect` belongs to the case in its first line `# case: <name>` (else to the same basename). The runner builds with `-N -l`, runs Delve and asserts each non-empty line of the `.expect` occurs in the transcript, in order.
