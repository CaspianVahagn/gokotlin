# P-36 · Codegen papercuts found by the coroutine work: trailing `return`, `Nothing` results, Unit branch as a value (Q255 Q257 Q258)

| Field | Value |
|---|---|
| Stage / WP | S1-S4 polish (plan), post-POC; split from P-35 by the sentinel 2026-12-03 |
| Depends on | P-28 |
| Route | scout |
| Spec | docs/open-questions.md Q255 Q257 Q258; docs/adr/0029-coroutines-on-goroutines.md (amendments); docs/adr/0003 (Unit) |

## Goal
The three codegen gaps that every-day coroutine code hits are fixed, so `fun main() = runBlocking { … }`, a block that ends in `throw`, and a `try` ending a lambda produce clean, vet-clean Go.

## Scope
- in: **Q255** no bare trailing `return` at the end of a Go function whose Kotlin body is an expression-bodied Unit function (`fun main() = runBlocking { … }`, `fun f() = println()`); existing golden output changes accordingly (regenerate, review the diff: only trailing `return` lines may disappear)
- in: **Q257** a lambda / scope block / function whose result type is `Nothing` (`coroutineScope { …; throw e }`, `withTimeout(1) { throw e }`, `fun fail(): Nothing = throw …`) compiles: treated as "no Go result" in `FuncTypes`, lambda signatures and the `unitTarget` choice; the call site after it is unreachable (no dead code emitted after it)
- in: **Q258** a Unit-valued branch of `try` / `when` / `if` that is assigned to an `any` (or other non-Unit) temporary does not emit `_t = unitCall()`; it emits the call, then stores `struct{}{}` (or the documented Unit value, ADR-0003)
- out: other trailing-control-flow polish not named here (new ticket if found)

## Deliverables
- `compiler/backend` changes (IrToGo / FuncTypes / function body emission)
- golden `codegen_papercuts` (new, directory case): the three shapes, incl. `coroutineScope { throw }` caught by the caller, under `.race`
- the existing coroutine goldens may drop their `<Unit>` workarounds where they were only needed for Q257 (keep the case semantics)
- Q255, Q257, Q258 marked resolved in docs/open-questions.md; dialect.md if user-visible

## Acceptance criteria
- [x] golden `codegen_papercuts` passes; its Go has no trailing bare `return`, no `_t = <unit call>`, and the `Nothing` block compiles without a type argument
- [x] every changed existing golden `.go` differs only by removed trailing `return` lines (or other changes listed and justified in the completion note)
- [x] `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` green
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Q255's note: `dropTrailingReturn` in `functionBody0` is the likely spot. For Q257 check how `throw` / `TODO()` are typed today (golden `todo_nothing`).

## Completion note
- Date: 2026-12-03
- Summary: **Q255** `functionBody0` calls `dropTrailingReturn` for a function whose result is Unit or Nothing (also lambdas and `init` functions: they all go through it), so `fun main() = runBlocking { … }`, `fun f() = println()` and a Unit lambda end without a bare `return`. **Q257** `TypeMapper.isNothing` / `isNoResult`: `Nothing` is no Go result in `IrToGo.signature`, `FuncTypes.map` (lambda and function types), `ret` (a `return throw …` writes only the statement), the `try` result temporary, `funcWiden` and the `@GoIntrinsic` `unitTarget` choice (`coroutineScope { …; throw e }` is `rt.CoroutineScopeUnit`, no type argument); a body that ends in a call of a `Nothing` function gets `panic(rt.Unreachable())` because Go cannot know it never returns. **Q258** `ExpressionToStatementLowering.into`: a Unit-valued branch stored in a temporary is the call as a statement, then `Unit` (`struct{}{}`); `funcWiden` of `() -> Unit` to `() -> Any` calls, then returns `struct{}{}` (this is the shape the `try` at the end of an `Any` lambda really has in IR). New golden `codegen_papercuts` (+ `.race`): the three shapes, `coroutineScope { throw }` and `withTimeout { throw }` caught by the caller. The `<Unit>` workarounds of goldens `cancellation_exception_catch`, `coroutine_exceptions` (coroutineScope and supervisorScope), `mutex` (`withLock`) and `timeout_nested` (`withTimeout`) are removed (their `.go` loses only a trailing `return`); the `runBlocking<Unit>` / `Channel<Unit>` ones were not Q257 and stay.
- Existing golden `.go` that changed (15 files, only by this): removed bare trailing `return` lines (cancellation, cancellation_exception_catch, channels, coroutine_exceptions, ctx_http, flow, inline_noinline, launch_async, mutex, sequences_basic, sequences_terminal, structured, suspend_basic, timeout_nested), plus consequences of that removal and listed here: the body of a lambda that is now empty prints as `func() {}` on one line (`inline_noinline`, `launch_async`, `flow`, `sequences_*`: the `{` / `}` lines and the `//line` of the removed `return` go with it), a few `//line` directives disappear where the removed statement was the one that carried them and the next statement is on the following Kotlin line (Go counts on from the previous directive), and `labeled_return` gains one `//line labeled_return.kt:24:5` after a `RunIt { println(..); return@RunIt }` lost its explicit `return` (the following statement now needs its own directive). Nothing else is added or changed.
- Deviations from ticket/spec (+ ADR link): none; the design is recorded as an amendment of [ADR-0029](../../docs/adr/0029-coroutines-on-goroutines.md) (P-36). `async { throw … }` (a `Deferred<Nothing>`) is not covered (Q279).
- Findings / open questions added to docs/open-questions.md: Q279 (Q255, Q257, Q258 marked resolved).
- Docs: `docs/dialect.md` (Nothing note of the scopes section).
- Verification: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` BUILD SUCCESSFUL (golden 249 passed, e2e 6 passed); `goldenTest -Pcase=codegen_papercuts --rerun-tasks` 5 times PASS; `git diff -U0 tests/` checked: removed lines are bare `return`, their `//line` and the braces of the lambdas that became `{}`.
