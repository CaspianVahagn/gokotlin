# P-248 · `use { }` and the other inlined `try` shapes without closures (readable Go output, follow-up of P-246)

| Field | Value |
|---|---|
| Stage / WP | readable Go output (after P-246) |
| Depends on | P-246 |
| Route | major |
| Spec | docs/adr/0006-exception-hierarchy.md (amendment P-246), docs/dialect.md#try-without-the-closure-p-246-adr-0006-amendment |

## Goal
The `try` shapes that P-246 left with the closure called at once because their `try` is not the statement that ends a function in the IR, although it
ends the function in the source: `use { }` and other inline functions with a `try`, a `try` nested at the end of a tail `try`, several Go calls in one
error-checked body.

## Scope
- in: `x.use { ... }` that ends a function (inlined into a returnable block `for { ...; break }` by ReturnableBlocks, so its `try` / `finally` is no tail
  `try` of the function: 15 closures in the goldens `use`, `use_go_closer`); the same for `withLock`-like inline functions whose block is not the last
  statement after inlining; a tail `try` whose body ends in another `try` (nested deferred handlers, golden `try_tail` `nested`); a body with several Go
  calls with an `error` and safe statements between them (one `if err != nil` per call, the catch duplicated or moved into a local func: measure);
  `val n = try { f() } catch ...` as `n, err := f()` without the `_t1` copy; `defer c.Unlock()` for a `finally` that calls a method on the receiver.
- out: anything that changes which exceptions a catch sees (ADR-0006 amendment rules stay).

## Deliverables
- `compiler/backend` (TryShapes, IrToGo; possibly a pre-pass that sees through the returnable block of `use`)
- goldens per shape plus negatives; the ADR-0006 amendment extended

## Acceptance criteria
- [ ] `use { }` that ends a function is `defer` in the function (the close and the suppressed exception exactly as `stdlib/src/kotlin/Closeable.kt`)
- [ ] goldens `use*`, `try_tail`, `try_error_checks`: every `.out` unchanged; genki counts before / after
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-246 (2026-12-12). The `try` of an inlined `use` sits inside `IrReturnableBlock` / the `for { break }` block of the inliner, followed by the
read of its result: `TryShapes.tail` would have to treat "the returnable block is the last statement and its result is returned" as the end of the
function.

## Completion note
- Date: 2026-12-13
- Summary: `use { }` at the end of a function, `withLock`-like inline functions (`Mutex.withLock`, `runCatching`) and a `try` at the end of a tail `try` (at function level and inside a `try` closure) are `defer`s in the function: `ReturnableBlocks.kt` no longer wraps an inlined tail `try` in `for { ...; break }`; `TryShapes.tailOf` sees through the blocks around the `try`, `val n = _t; return n` and nested `try`s; `IrToGo.kt` `tailTry` / `closureBody` write the defers. `val n = try { f() } catch ...` on an error check is `n, err := f()` without the `_t1` copy (`tryCopiesOf`). New goldens `use_tail`, `try_tail_nested`; 15 goldens' `.go` changed, no `.out` changed. Closures called at once in the changed goldens 91 -> 67, once-loops 35 -> 12; genki 115 -> 112 closures (measured before the last two code edits).
- Deviations: scope narrowed by the sentinel after a context handoff (`docs/handoff/2026-12-13-p248-try-shapes.md`): several Go calls in one error-checked body and `defer c.Unlock()` on a receiver moved to P-272. ADR-0006 section "Extension (P-248, 2026-12-13)".
- Findings: P-273 (pre-existing, silently wrong: inline body ending in `if (c) return a else return b` after an early `return` never terminates; verified on v0.7.0-alpha), Q665 (lambda initialising a top-level property gets the previous function's read set).
- Verification: agent, in its copy: the 15 changed goldens + `try_stdlib`, `inline_nonlocal_return`, `inline`, `use_tail`, `try_tail_nested` green (Delve stage of `debugger_tour` skipped, no `dlv`). Sentinel, in the main tree after the merge: see below.
  Sentinel 2026-12-13, main tree after the merge: the 19 goldens above + `use_tail`, `try_tail_nested` -> all pass. `launcherSync` (gokt/ `Aot.go`, `Delegate.go`) and the full gate run with the batch.
