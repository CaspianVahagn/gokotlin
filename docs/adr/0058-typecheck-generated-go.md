# 0058 · `gokt build` type-checks the generated Go with `go/types`

## Status

Accepted (owner, 2026-12-21: `go/types` from Go code, not `go vet`, not `go build`; on by default).

## Date

2026-12-21

## Context

EV-011 (eva-ui-task-manager): `gokt build` exited 0 on Go that does not type-check; only the later `go build` failed, with Go messages that read like an error of
the user's program. The goldens prove known shapes only. A compiler bug that emits invalid Go must be reported by `gokt build`, as the compiler's.

Options weighed (cost measured on copies of goktmark, 75 Go files, and genki, 84 files; Go 1.26, warm build cache, idle machine):

| option | warm | cold build cache | verdict |
|---|---|---|---|
| `go build ./gen/...` | 0.23 s / 0.09 s | 5.0 s / 20 s | compiles and links nothing new when warm; its output is the user-facing Go text without the compiler's blame |
| `go vet ./gen/...` | 0.08 s (goktmark) | like `go build` | vet is not a type check of the generated Go alone and reports style findings |
| `go/types` over `go/packages` (`gokt-bind -check`) | 0.16 s / 0.23 s | 5.4 s / 19.6 s | chosen: structured errors with the generated position, the `//line` origin can be mapped, only the packages of `gen/` are checked from source |

The cold cost is the compile of the dependencies into the build cache, which the `go build` / `go run` that follows needs anyway (the check also compiles the
`gen/` packages for their export data, so the next `go build` reuses them).

## Decision

1. After the compile and the `go.mod` completion, the native `gokt` runs `gokt-bind -check [-test] [-tags ...] ./gen/...` in the project (one new mode of the existing
   binary, `bind/internal/check`): `go/packages` loads the packages of `gen/` from source with type information and their imports from export data (no `NeedDeps`).
   The JVM compiler does not check: it has no `go.mod` completion and no Go tool in the request path (ADR-0033 amendment P-252/P-253), and every command reaches the
   native `gokt` first.
2. All of `gen/` is checked, the packages of gokotlin libraries (they are generated into `gen/` with the program, ADR-0045) included, `_test.go` files for
   `gokt test`. An incremental subset is not worth the saving: unchanged packages are build-cache hits.
3. A problem is `gokt: internal error: the compiler generated Go that does not type-check ...` with up to 10 lines `gen/x.go:L:C: <Go message> (Kotlin: path.kt:line)`,
   the Kotlin origin being the `//line` directive above the position (the directives are switched off while parsing, so the Go position stays the generated one),
   a request to report the bug, exit 1. The build is not recorded in `build/gokt/last-build`, so the next build compiles and checks again.
4. `GOKT_TYPECHECK=0` turns the check off. A `go.mod` that could not be completed, a `gokt-bind` that cannot run or a package list that fails are warnings that
   skip the check: `go build` reports those itself and they are not statements about the generated Go. A missing import after a completed `go.mod` is a type error.
5. Test hook, not user-facing: `GOKT_TEST_INVALID_GO=1` makes the driver append a statement that parses but does not type-check to the first written file
   (`CliTest`).

## Consequences

- A build costs 0.15 to 0.25 s more on warm projects of 75 to 85 files, against 15 to 18 s of a compile in a cold JVM (noise of the measurement is larger).
- `gokt-bind` is now also a type checker: a gokt whose `gokt-bind` is older than the check refuses nothing but cannot check (warning, exit code 2 of the old binary).
- The Gradle plugin and the JVM CLI reach the check through the native `gokt` like every other command.
