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

## Amendment (P-284, 2026-12-13): the Go test's `t` as an explicit parameter

Owner answer OQ1 of `docs/spec/08-stdlib-dsls.md` (2026-12-13): a test that needs Go's `*testing.T` (temp directories, cleanups, helpers, logs, subtests, P-285) declares it.

- A `@Test` function takes no parameter or exactly one, of type `go.testing.T` (`import go.testing.T`, the bound struct, a `*testing.T` in Go). The generated wrapper is unchanged and passes its own `t` on: `func TestX(t *testing.T) { defer rt.TestRecover(t); <hooks>; X(t) }`. The test function is an ordinary Go function `func X(t *testing.T)`; a member of a test class is the method `X(t *testing.T)`, called as `subject.X(t)`.
- The parameter keeps the user's name (`fun x(tt: T)` is `func X(tt *testing.T)`, called `X(t)`): the wrapper and the test are two Go functions, so there is no second declaration of `t` and nothing is shadowed or rebound. The wrapper's own names (`t`, `subject`) are named like every local; a package-level name `t` that the wrapper calls makes the wrapper's parameter `t_`.
- In a class whose methods take `t: T`, the Go receiver does not take the name of that parameter: `TimerTest` has the receiver `tt` (the capitals of the class name), so the method reads `func (tt *TimerTest) Ticks(t *testing.T)`. Other classes keep the first-letter receiver.
- `@BeforeTest` / `@AfterTest` take no parameter, as before (a hook gets no `t`); `@Ignore` stays `t.Skip("ignored")` without calling the test.
- Diagnostics, at the parameter: another type (also `T?`; `go.testing.B` and `F` are named: benchmarks and fuzz tests are not supported), a second parameter, a default value; at the function: an extension receiver, context parameters, type parameters, `suspend` (as before).
- Rejected alternatives: the implicit `t` of the "Alternatives rejected" list above stays rejected (it would infect every signature and is invisible in the source); a receiver form `fun T.x()` reads as an extension of `T` and would make `this` the test object; a hidden binding `tt := t` in the wrapper for another name is pointless, as the wrapper only passes the value on.
- A plain `t.run(name) { st -> }` is Go's `t.Run`: an assertion failure in it is a panic in the subtest's goroutine, which no `rt.TestRecover` sees, and it ends the test binary. Crash-safe subtests (`rt.Subtest`, `T.subtest`) are P-285 and build on this parameter.

Golden `test_t_parameter` (hooks, class with receiver `tt`, object, `@Ignore`, another name, a helper with `t.helper()` whose failure is reported at the caller's line), golden `test_t_parameter_unsupported` (the diagnostics), e2e `kotlin_tests` (`t.tempDir()`, `t.cleanup { }`, `t.helper()`).
