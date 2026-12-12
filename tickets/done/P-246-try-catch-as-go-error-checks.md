# P-246 · `try` without closures: Go errors caught as `if err != nil`, a whole-body `try` with the function's own `defer`, `try`/`finally` and `use` as `defer`

| Field | Value |
|---|---|
| Stage / WP | Readable Go output (owner request 2026-12-12, measured over 399 goldens / 74k lines and genki gen/ 259 files / 100k lines) |
| Depends on | P-242, P-243 |
| Route | major |
| Spec | ADR-0006 exception hierarchy (amendment required), S4-02 / S4-11 try lowering, `rt.Check`, P-234 `cannotComplete` |

## Goal
The most common `try` shapes compile to the Go a Go developer writes, without an immediately-invoked closure, `recover`, a type switch and flag/result temporaries.

## Scope
- in: (A) **error checks:** a `try` whose body can throw only through Go `(T, error)` calls (`rt.Check`/`rt.Check2`... sites) and whose catches are `Exception`, `GoError` (or `Throwable` minus what cannot occur) becomes `x, err := f(); if err != nil { <catch with e bound to the GoError> }`. Needs a conservative may-throw analysis: `!!`, casts, indexing, division, calls of Kotlin functions or lambdas, `rt.NonNil` checks etc. make the shape ineligible. (B) **function-level:** a `try`/`catch` that is the whole body (or the tail) of a function uses a named result and a `defer func(){ recover... }()` in the function itself, no IIFE, no `_tN` return flag. (C) **`try`/`finally` / `use { }`** covering the rest of the function body is a plain `defer` in the function. Write the rules as an ADR-0006 amendment (owner approved the direction 2026-12-12).
- out: changing exception semantics: every program behaves exactly as before (catch order, rethrow, `finally` with jumps, nested try, coroutines).

## Acceptance criteria
- [x] ADR-0006 amendment with the three shapes, the may-throw rule, and the cost table (panic/recover vs error check: a Go benchmark in rt with numbers)
- [x] genki counts before/after: `recover()` (434), `func() {` IIFE openers (1555), lines of generated Go; goldens the same
- [x] golden per shape plus negative cases (an ineligible body keeps today's form); every golden `.out` unchanged; `finally_jump`, `try_catch*`, `defer_in_try`, `use*`, `timeout_nested`, coroutine goldens pass
- [x] e2e suite green (the genki-like interop apps exercise Go errors)
- [x] Definition of Done (CLAUDE.md) satisfied, in particular item 3 (readable output) and 4 (`//line` mappings stay correct)

## Notes
Largest single source of Go lines and runtime cost found in the measurement. Panics stay the mechanism for Kotlin exceptions; only the catch sites that can see a Go error directly change.

Golden `.go` files change wholesale: regenerate with `-PupdateGolden`, but every `.out` (program output) must stay byte-identical, which is the behaviour check. `gokt/` (generated launcher) is regenerated with `./gradlew launcherSync`; `launcherCheck` must pass. Report before/after counts of the targeted patterns and total generated lines.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-12
- Summary: three `try` shapes compile without the closure called at once (ADR-0006 amendment P-246). Analysis in
  `compiler/backend/.../codegen/TryShapes.kt` (`errorCheck`: one Go call with an `error` + statements that cannot throw, one catch of
  `Exception`/`GoError`/`Throwable`, no `finally`; `tail`: the `try` that ends a function, also `var _t; try; return _t`), Go in `IrToGo`
  (`errorCheckTry`, `errorCatch`, `tailTry`, `bodySignature` = the named result `result`/`result_N`, `dropElseAfterReturn`), the raw Go call without
  `rt.Must`/`rt.Check` in `GoCalls.errorSite`, `ClassHost.bodySignature` for methods / companion / lifted members. `rt.Catch[T](err)` (rt/gocall.go) is
  the exception `rt.Must` threw, thrown on when it is no `T`; `rt/catch_test.go` has its table test and the cost benchmark. Shape A:
  `n, err := strconv.Atoi(s); if err != nil { e := rt.Catch[rt.GoError](err); ... }` (rest after the `if`, or in its `else`, or `err == nil` for an
  empty catch); shape B: `func Safe(n int) (result int) { defer func() { if _t1 := recover(); ... result = -1 ... }(); return Risky(n) }`; shape C:
  `_t1.Lock(); defer _t1.Unlock(); return b.balance`. Goldens `try_error_checks` (shape A + negatives: two calls, a Kotlin call, `println` in the body,
  another catch class, a `finally`, integer division) and `try_tail` (B/C + negatives: a statement after the try, `return` in `finally`; name clash
  `result_1`, a body name the function has twice, a lambda, a nested try, a `when` value). Their `.out` files were produced by the compiler before P-246
  (identical output).
- Counts (`/tmp/gokt-measure.py`; try closures = `func() {` followed by `defer`):

  | Measure | goldens before | goldens after (same 408 files) | genki before | genki after |
  |---|---|---|---|---|
  | lines of generated Go | 73574 | 72961 | 72517 | 70584 |
  | try closures called at once | 295 | 192 | 439 | 199 |
  | `func() {` openers | 709 | 599 | 1074 | 805 |
  | `recover()` | 246 | 239 | 305 | 276 |
  | `var _tN` | 514 | 485 | 894 | 736 |
  | `return _tN` | 65 | 40 | 224 | 82 |
  | `rt.Must(`/`rt.Check(` | 182 | 175 | 814 | 785 |
  | error checks (`rt.Catch[`) / named results | 0 / 0 | 7 / 16 | 0 / 0 | 29 / 34 |

  (`recover()` stays in shape B, which still recovers, in the function's own `defer`; the new goldens add 2 files, 936 lines.)
- Deviations from ticket/spec ([ADR-0006 amendment](../../docs/adr/0006-exception-hierarchy.md)):
  - `use { }` is not shape C: the inliner turns it into a returnable block (`for { ...; break }`), so its `try` never ends a function in the IR
    (15 closures in the goldens, 0 in genki). Follow-up ticket P-248 (also nested tail `try`, several Go calls per check, the `_t1` copy of
    `val n = try {...}`).
  - Shape A is limited to one Go call per body and a single catch clause; a Go function with an `error` is trusted not to panic (Q602).
  - The genki example of the brief (`json.Unmarshal` then `err.Error.Message`) is not shape A: a JSON `null` makes the field read throw (Q603).
  - Two observable changes, both towards Kotlin/JVM: a stack trace through a tail `try` no longer shows the closure's extra frame of the same function
    (`stacktrace.panic`: `main.Rethrowing (stacktrace.kt:36)` gone), and Delve shows `main.Guarded` instead of `main.Guarded.func1` for the body of
    such a `try` (`tests/debug/debugger_tour/break.dlv.expect`, `intellij-plugin/.../DebuggerTourTest.kt` updated; the IntelliJ test was not run).
  - `docs/dialect.md` updated; the docs site (`../gokotlinDocs`, `documentation-static/`) is not, by the brief (left for the sentinel / DOC-05).
- Findings / open questions added to docs/open-questions.md: Q602 (panics inside Go functions with an `error` are not caught by an error check),
  Q603 (the genki example; Go struct pointers decoded from JSON). New ticket P-248.
- Verification: `goldenTest -PupdateGolden` then `goldenTest`: 478 passed, `git diff --name-only -- 'tests/**/*.out'` empty;
  `:compiler:backend:test :compiler:driver:test` green, no assertion changed; `launcherSync` (8 files of gokt/ regenerated) + `launcherCheck` OK;
  `:cli:installDist e2eTest` 24 passed; export fixture regenerated (unchanged) + `interopTest` 9 passed; `(cd rt && go vet ./... && go test ./...)`
  ok, `go test -bench Try -benchmem` (quiet run: closure 7.5 ns / 3.3 us, function defer 6.2 ns / 3.2 us, error check 1.9 ns / 1.8 us; 0 allocs on
  success, 624 B / 4 allocs on failure for all); genki copy rebuilt with the new CLI (root and app), `go build`, `go vet` (only the known lostcancel
  warnings of Local.kt), `go test ./...` and `gokt test` green with rt replaced by this tree's.
