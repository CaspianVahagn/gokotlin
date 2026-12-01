# Debugging generated Go at the Kotlin source

The generated `.go` carries `//line file.kt:line:col` directives (spec 02#line-emission), so panics, stack traces and Delve refer to `.kt` files and lines. Directives are written at column 1 and only where the Go line stops mapping to the Kotlin line.

## Path form (Q3)

- Default: paths relative to the compile root (`--line-paths=relative`), forward slashes. Goldens are machine independent. Delve sets breakpoints by `fib.kt:3`, shows frames as `./fib.kt:3`, and cannot list the source (the `.kt` is not next to the `.go`).
- `gokotlin-driver compile … --line-paths=absolute`: absolute paths for IDE sessions, full source listing in Delve. Not used for committed goldens.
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

## VS Code

With the Go extension, set `"debug.allowBreakpointsEverywhere": true` so breakpoints can be placed in `.kt` files, and use a launch configuration of `"mode": "debug"` on the generated package. Add `"buildFlags": "-gcflags=all=-N -l"`. For source display use absolute line paths.

## Debug test cases (`tests/debug/`)

A case is `<name>.kt` (+ `.out`, optional `.panic`, `.go`) as in `tests/golden`. A `*.dlv` script with `*.dlv.expect` belongs to the case in its first line `# case: <name>` (else to the same basename). The runner builds with `-N -l`, runs Delve and asserts each non-empty line of the `.expect` occurs in the transcript, in order.
