# Debugging generated Go at the Kotlin source

The generated `.go` carries `//line file.kt:line:col` directives (spec 02#line-emission), so panics, stack traces and Delve refer to `.kt` files and lines. Directives are written at column 1 and only where the Go line stops mapping to the Kotlin line.

## Path form (Q3)

- Default (`--line-paths=relative`): the path is relative to the **directory of the Go file that holds the directive**, forward slashes (P-298, ADR-0011): `gen/cmd/app/Main.go` of a project carries `//line ../../../src/main/kotlin/Main.kt:4:1`. Go resolves a relative `//line` file against the directory of the Go file, so a stack trace, a panic trace, a `go vet` position and Delve name the real `/project/src/main/kotlin/Main.kt`, and the binary holds no build-machine path (a trace prints the path of the machine it was built on only through Go's own resolution). A source outside the project root (a `module:` library) keeps its absolute path. The form depends on the output layout; a `gen/` tree that is moved away from the project no longer resolves. Goldens are machine independent (the golden runner compiles with the Go files taken to lie next to the `.kt`, so they read `fib.kt:3`). Delve sets breakpoints by `fib.kt:3` (a suffix match).
- `gokotlin-driver compile … --line-paths=absolute`, or `gokt build --debug` / `gokt debug` for a project: absolute paths for IDE sessions, full source listing in Delve. Not used for committed goldens.
- Go panic traces print the resolved path (`/project/src/main/kotlin/Main.kt:4`); the e2e case `line_paths` checks that every `.kt` file a trace names exists.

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
- IntelliJ with the gokotlin plugin (`intellij-plugin/`, ADR-0012, docs/ide.md "IntelliJ plugin"): gutter breakpoints in `.kt` files and Debug on `fun main` need no `--break`, no Go plugin and no manual attach. The plugin runs `gokt debug --listen 127.0.0.1:0`, reads the port, attaches its own Delve client (JSON-RPC) and sends each breakpoint as `CreateBreakpoint {file: <abs .kt>, line}`, also while the program runs (halt, set, continue). Step over / into / out, frames and locals work; S8-11 completes it (section "IntelliJ debugger" below; GUI checks pending user verification);
- VS Code: see below.

`dlv` is looked up on `PATH`, then `$(go env GOPATH)/bin/dlv`; without it `gokt debug` says so and the scripted test is skipped. The native `gokt` runs the session itself (P-252b): Ctrl+C reaches Delve, which ends the program, and `gokt debug` exits with Delve's exit code. Inlined code maps to its call site (above): you cannot step into an inline function. Debug builds write `gen/` with absolute paths: do not commit it; `gokt run` / `gokt build` rewrite it with relative paths.

## IntelliJ debugger (S8-11, ADR-0027)

The gokotlin plugin (`intellij-plugin/`, tested with IntelliJ IDEA 2026.2.3 Ultimate, build range 262.*) debugs a gokotlin program like a Kotlin/JVM one: Run / Debug on `fun main`, every breakpoint kind in the `.kt` file, stepping that stays in Kotlin code. No GoLand, no Go plugin, no `--break`, no manual attach. Check it on `tests/debug/debugger_tour/debugger_tour.kt` (a program with a target for each feature) and `tests/e2e/io_writer`.

| Feature | How | Limit |
|---|---|---|
| line breakpoint | gutter click, also while the program runs | a line without Go code (a comment, a declaration, code the compiler removed) is marked invalid with the reason and the next line that has code |
| line vs lambda | on a line with code before a lambda, the gutter offers "Line" and "Lambda" | the plugin lets the hits of the other scope through (a stop and a continue) |
| conditional | the condition field, **Go syntax** over the generated names: `i == 3`, `c.Total > 4`, `len(xs) > 2`; `this` is the receiver, `null` is `nil`, a keyword local is `type_` | Kotlin syntax (`?.`, `!!`, string templates, `.size`) is not translated: the error carries a hint |
| hit count | the "Hit count" field: `3` the third hit, `>= 3` from the third on, `% 2` every second | Delve's hit conditions |
| log point | "Evaluate and log" and "Suspend: none"; the expression is Go syntax | each hit stops and continues (Q241) |
| method breakpoint | on a `fun` line choose "Method f": the Go function, and for a member of an open class every override in its subclasses | name based class list (Q245); no interface members, extensions, constructors |
| exception breakpoint | View Breakpoints (Ctrl+Shift+F8), "+", gokotlin Exception: class (subclasses match), caught / uncaught | "uncaught only" stops in `rt.Uncaught` and shows the `throw` line; "caught only" is the same as thrown (Q240) |
| Run to Cursor, temporary breakpoint | as in any IDE | |
| Step Into / Over / Out | stay on `.kt` lines: into `rt`, the Go library, the `try` closure wrappers, the function header and `try {` lines, the constructor chain (`initBase`, ADR-0002) is a step over; Step Over / Into go by lines | the setting Tools \| gokotlin "Show library frames" turns the filter off |
| Smart Step Into | the calls of the line | |
| frames | Kotlin names (`Counter.add`, `guarded`, `Square.<init>`); `rt`, Go library and runtime frames are collapsed; a `try` closure is its function; other goroutines that are in Kotlin code are listed | names are the Go names reversed (Q243) |
| coroutines | a suspend frame has no `ctx` variable (the synthetic context parameter), the scope of a coroutine lambda (`launch { }`, `runBlocking { }`) is `this`; Step Into on a builder call enters the body (the `rt` builders `RunBlocking`, `Launch`, `Async`, `CoroutineScope`, `WithTimeout`, `NewFlow`, `Produce` are glue); each coroutine is a goroutine, so the goroutine list is the list of coroutines that are in Kotlin code | the exception trace of a failed child shows the child's frames only, the parent's are not stitched on (ADR-0029 section 10) |
| variables | `this`, Kotlin field names, no `_t<n>`, a nil box is `null`, a lazy property is its value or "not initialized", `Pair` / `Triple` `(a, b)`, lists and maps with elements, enums `Color.GREEN`, data classes `Point(x=1, y=2)`, an open class shows the subclass fields, an exception `IllegalStateException: message` | |
| evaluate, watches | Go syntax over the generated names | no Kotlin syntax; the hint says so |
| inlined code | a breakpoint inside an `inline fun` body is invalid: "inlined, set it at the call site" | the body has no Go code of its own (Inlined code, above) |

Scripted tests (no GUI): `./gradlew -p intellij-plugin test` runs each breakpoint kind, the step filter, the frame names and the renderers against a real Delve on `tests/debug/debugger_tour/` (`DebuggerTourTest`, needs `./gradlew :cli:installDist`, `dlv` and `go`; skipped without), plus the pure logic (`GoktLogicTest`) and the PSI rules (`GoktPsiTest`). `tests/debug/debugger_tour/break.dlv` is the same program under the Delve CLI (a conditional breakpoint and the exception stop on `runtime.(*_panic).start`).

Remote debugging of a deployed binary stays `gokt build --debug` and `dlv exec --headless`; `go test` debugging and Kotlin-syntax evaluation are not part of the plugin.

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
