# S4-02 · `throw`, `try`/`catch`/`finally` (statement + expression)

| Field | Value |
|---|---|
| Stage / WP | S4.2, S4.3 (plan) |
| Depends on | S4-01, S1-02 |
| Route | scout |
| Spec | docs/spec/05-exceptions.md#try-lowering |

## Goal
Lower `throw` to `panic` and `try`/`catch`/`finally` to a closure with `defer`/`recover`, preserving Kotlin control-flow semantics.

## Scope
- in: `throw e` -> `panic(e)` (Nothing-typed, ends branch); `try` statement and expression (`val x = try { } catch ... `, via `_tN` per S1-02); multiple catch clauses matched in order via `is` check on `rt.ToThrowable(recovered)`; non-matching -> re-panic of the original value; `finally` always runs (reuse `FinallyBlocksLowering`); exception thrown in catch/finally; nested try; `return`/`break`/`continue` inside `try`/`catch`/`finally` crossing the closure boundary via flag + value temporaries; `try` in loops and in inline lambdas.
- out: Go runtime panic conversion details (S4-03: until then only `*Throwable` handled by `ToThrowable`); `use` (S4-04); `Result` (S4-05); stack trace line mapping assertions (S4-06); `Nothing`-returning funcs (S1-02).

## Deliverables
- `tests/golden/try_catch.kt` + `.out` + `.go` (new) – catch order, finally ordering, rethrow, try as expression, nested, return from try/finally, break/continue in loop
- `tests/golden/throw_uncaught.kt` + `.out` + `.panic` (new) – exit code 2, trace names the `.kt` line
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/TryCatchLowering.kt` (new) – closure + defer/recover, control-flow flags; evaluate `FinallyBlocksLowering` for finally inlining before choosing
- `rt/try.go` (new) – helpers if needed (`rt.Recover`, `rt.Rethrow`); `rt/try_test.go`
- `docs/dialect.md` – "Exceptions: try/catch"

## Acceptance criteria
- [x] `try { f() } catch (e: IllegalStateException) { ... } finally { ... }` emits closure with a single `defer func(){ if r := recover() ... }()`; `recover()` is called directly inside the deferred func
- [x] non-matching exception propagates unchanged to the outer `try` (same `*Throwable` pointer, original stack)
- [x] `finally` runs on normal, exception, `return`, `break` paths (each in `.out`)
- [x] `val x = try { 1 } catch (e: Exception) { 2 }` assigns `_tN` in both paths
- [x] `return v` inside `try` in a function returns `v` (flag + temp checked after the closure call); finally still runs
- [x] exception thrown inside catch replaces the in-flight one; inside finally replaces both
- [x] uncaught throw: stdout/stderr `Exception in thread "main" <Kind>: <msg>`, exit code 2
- [x] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- recover only works when called directly by the deferred function: do not wrap in helpers that call `recover()` themselves; pass `recover()` result into helpers.
- Non-local return out of a `try` closure: use named results or `_ret`/`_retv` temporaries; avoid closures when the try has no catch (finally only -> plain `defer` in an IIFE).
- Go `panic(nil)` / `runtime.Goexit` edge cases: document, not handle.
- Performance: each `try` allocates a closure; acceptable for POC.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `throw e` is `panic(e)` (any exception value; `IrToGo.throwStatement`). A `try` is one func literal called at once with `defer` for the `finally` and one `defer func() { if r := recover(); r != nil { switch e := rt.ToThrowable(r).(type) { ... default: panic(r) } } }()` for the catches (`IrToGo.tryStatement`, `catchHandler`); `recover()` is called directly in the deferred literal, a non-matching exception is re-panicked with the original value. `return` / `break` / `continue` that leave the closure set a flag (`bool`, or an `int` for several ways out) and a result temporary and return; the code after the call repeats the jump in the surrounding context (nested tries and labeled loops recurse; a `try` of type Nothing makes its last way out unconditional, so it can end a function). `try` as an expression: `ExpressionToStatementLowering` (`tryStmt`) gives it the `_tN` assigned by the body and each catch. Uncaught: every `main` starts with `defer rt.Uncaught()` (`rt/try.go`): `Exception in thread "main" <Kind>: <message>` + frames on stderr, exit status 2. The interim panics of S4-01 are real exceptions now: `!!` (`rt.NPE`, Q97), failed `as` (`rt.CCE` / `rt.As`, Q100) and enum `valueOf` (`IllegalArgumentException`, Q90). Goldens `try_catch`, `try_catch_more`, `throw_uncaught` (+ `.panic`), `try_unsupported` (`.err`); rt tests in `rt/try_test.go`. ADR-0008.
- Deviations from ticket/spec (+ ADR link): no `TryCatchLowering.kt`: the closure, `defer`, type switch and flags are Go constructs with no IR form, and the jump dispatch needs the loop labels of IrToGo, so the `try` stays an `IrTry` through the IR passes and is generated in `IrToGo` ([ADR-0008](../../docs/adr/0008-try-catch-closure.md)). `FinallyBlocksLowering` was evaluated and not used (needs a `CommonBackendContext`; `defer` already gives its result; Q132). `rt/try.go` holds only `Uncaught`: no `Recover` / `Rethrow` helpers are needed because `recover()` stays in the generated deferred literal. Every `main` gets `defer rt.Uncaught()`, so all 93 goldens with a `main` changed by that line and the `rt` import (Q136). `try_unsupported` covers the two constructs reported unsupported (jump out of `finally`, `return` in a `try` of a constructor; Q134).
- Findings / open questions added to docs/open-questions.md: Q132 (FinallyBlocksLowering), Q133 (frames of an uncaught exception), Q134 (jumps out of finally / constructor), Q135 (stdlib string panics, ticket S4-08), Q136 (`defer rt.Uncaught()` in every main). Resolved: Q90, Q97, Q100.
- Verification: `./gradlew check :stdlib:checkStdlib` green (112 golden cases incl. the 4 new, JVM unit tests); `(cd rt && gofmt -l . && go vet ./... && go test ./...)` and `(cd bind && go vet ./... && go test ./...)` green. Changes to existing goldens: all `.go` of cases with a `main` (+ `defer rt.Uncaught()`, rt import), enum `valueOf` panics (`enums`, `nullability`, `extensions_members`: `rt.NewIllegalArgumentException`), `nullability.go` (`throw Throwable("missing")` is `panic(rt.NewThrowable(...))`), `.panic` of `nullability_npe`, `casts_cce`, `enums`, `collection_empty` (uncaught format). `e2eTest` does not exist yet (S5-10): skipped. Exit status 2 of an uncaught exception: `rt.TestUncaughtExits` (the golden runner only checks for a non-zero exit, `go run` reports 1).
