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
- [ ] `try { f() } catch (e: IllegalStateException) { ... } finally { ... }` emits closure with a single `defer func(){ if r := recover() ... }()`; `recover()` is called directly inside the deferred func
- [ ] non-matching exception propagates unchanged to the outer `try` (same `*Throwable` pointer, original stack)
- [ ] `finally` runs on normal, exception, `return`, `break` paths (each in `.out`)
- [ ] `val x = try { 1 } catch (e: Exception) { 2 }` assigns `_tN` in both paths
- [ ] `return v` inside `try` in a function returns `v` (flag + temp checked after the closure call); finally still runs
- [ ] exception thrown inside catch replaces the in-flight one; inside finally replaces both
- [ ] uncaught throw: stdout/stderr `Exception in thread "main" <Kind>: <msg>`, exit code 2
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- recover only works when called directly by the deferred function: do not wrap in helpers that call `recover()` themselves; pass `recover()` result into helpers.
- Non-local return out of a `try` closure: use named results or `_ret`/`_retv` temporaries; avoid closures when the try has no catch (finally only -> plain `defer` in an IIFE).
- Go `panic(nil)` / `runtime.Goexit` edge cases: document, not handle.
- Performance: each `try` allocates a closure; acceptable for POC.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
