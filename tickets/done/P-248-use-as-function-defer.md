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
