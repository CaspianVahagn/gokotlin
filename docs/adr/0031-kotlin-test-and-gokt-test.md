# 0031 · kotlin.test and `gokt test`

## Status

Accepted (owner 2026-12-03: P-45 decisions #1 (c), #2 (c), #3 (a), #4 (a))

## Date

2026-12-03

## Context

Plan S8.3 maps `kotlin.test` to `go test`. Today there is no `kotlin.test` in the stdlib and no way to run a Kotlin test; the repository's e2e projects use hand-written Go tests. The pieces that exist: Go's `testing` reports positions through `runtime.Caller` (which honours `//line`), exceptions are Go panics (the exception model of `docs/spec/03-*`), `rt` holds the runtime support, the golden runner can compare several output files per case.

## Decision (owner 2026-12-03: P-45 decisions 1-4 as recommended)

1. `kotlin.test` is a gokotlin stdlib package written in Kotlin; assertions throw `AssertionError` (a `Throwable`, so `assertFailsWith` is an ordinary `try`/`catch`).
2. The lowering finds `@Test` functions (top-level and in classes, one instance per test) and emits, per Go package, a `*_test.go` file with `func TestName(t *testing.T)` wrappers; each wrapper runs the test body inside one `defer`/`recover` that turns an `AssertionError` (or any uncaught exception) into `t.Fatalf` with the Kotlin position.
3. `@BeforeTest` / `@AfterTest` become calls in the wrapper; `@Ignore` becomes `t.Skip`.
4. Test sources are `src/test/kotlin`, generated into the same Go package as `src/main/kotlin`.
5. `gokt test` = `gokt build` (with test sources) + `go test ./...`; flags after `--` go to `go test`.

## Consequences

- No goroutine-local state and no change to the signature of user functions.
- The first release can ship `gokt test` as "build + go test" for hand-written Go tests (P-45 decision 1, option c) and add the Kotlin tests later without changing the command.
- `_test.go` generation is new for the printer and the golden runner (two expected files per case).

## Alternatives rejected

- Hidden `*testing.T` parameter on helpers (infects every signature).
- Goroutine-local current test in `rt` (needs goid tricks or a context everywhere; the coroutine design, ADR-0029, already limits what a function can see).
- A JVM test runner for Kotlin tests (the program is Go; semantics differ, e.g. 64-bit `Int`, D1).
