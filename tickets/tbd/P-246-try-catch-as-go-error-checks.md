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
- [ ] ADR-0006 amendment with the three shapes, the may-throw rule, and the cost table (panic/recover vs error check: a Go benchmark in rt with numbers)
- [ ] genki counts before/after: `recover()` (434), `func() {` IIFE openers (1555), lines of generated Go; goldens the same
- [ ] golden per shape plus negative cases (an ineligible body keeps today's form); every golden `.out` unchanged; `finally_jump`, `try_catch*`, `defer_in_try`, `use*`, `timeout_nested`, coroutine goldens pass
- [ ] e2e suite green (the genki-like interop apps exercise Go errors)
- [ ] Definition of Done (CLAUDE.md) satisfied, in particular item 3 (readable output) and 4 (`//line` mappings stay correct)

## Notes
Largest single source of Go lines and runtime cost found in the measurement. Panics stay the mechanism for Kotlin exceptions; only the catch sites that can see a Go error directly change.

Golden `.go` files change wholesale: regenerate with `-PupdateGolden`, but every `.out` (program output) must stay byte-identical, which is the behaviour check. `gokt/` (generated launcher) is regenerated with `./gradlew launcherSync`; `launcherCheck` must pass. Report before/after counts of the targeted patterns and total generated lines.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result (incl. before/after counts of the patterns below over tests/golden and genki's gen/)
