# P-294 · Inline call in statement position: a lambda that ends in a Unit `if (..) return` fails with `unsupported: type kotlin.Unit`

| Field | Value |
|---|---|
| Stage / WP | follow-up of P-280 (spec 08 §1) |
| Depends on | — |
| Route | major |
| Spec | docs/spec/08-stdlib-dsls.md#1 (transaction), gokotlin-implementation-plan.md §2 (inline functions) |

## Goal
A statement-position call of an inline function with a `try/finally` body (`db.transaction { .. }`, `forEachRow`, `withTempDir`, ...) compiles when its lambda contains a non-local `return` and its last statement is a Unit value.

## Scope
- in: the func-literal / result-temporary shape that the inliner + `TryShapes` builds for such a call; a `Unit`-typed result temporary must not be emitted (no `var _tN Unit`), the Unit value is dropped.
- in: same check for Unit-returning stdlib ext bodies (`forEachLine`, `copyFile`, `writeAtomic`) called with a lambda that returns non-locally.
- out: the readability of the shape (P-291).

## Deliverables
- compiler fix in `compiler/backend` (TryShapes / IrToGo result temporaries)
- golden `inline_unit_nonlocal_return` (new): `db.transaction { exec(..); if (c) return "x" }`-shaped call with a user-defined inline try/finally function (no DB needed), tail and mid-function, plus a `forEachLine` variant
- the `earlyReturn` workaround (last value `1`) in `tests/e2e/sql_dsl` removed

## Acceptance criteria
- [x] golden `inline_unit_nonlocal_return` green; output shows the finally runs on the non-local return and on the normal exit
- [x] `e2eTest -Pcase=sql_dsl` green without the workaround
- [x] Q698 closed (moved to `docs/close_questions.md`)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-280 (Q698): error `unsupported: type kotlin.Unit` at the call; giving the block a last value (`1`) makes it compile and roll back correctly. Today it is a diagnostic, not wrong Go. Probably the same family as Q692 (expression-body Unit callers lose the tail `defer`; `TryShapes.tailOf` expects a temporary).

## Completion note (2026-12-13)
- Cause: not the func-literal shape itself. `transaction` (and the golden's `tx`) keeps the block's value in `val result = block()` until the commit; with `T = Unit` that is a local of type `Unit`, which IrToGo could not declare (`unsupported: type kotlin.Unit`). Any `Unit` local failed the same way (`val x = println()`); with a last value (`1`) the local had a type.
- Fix: new `compiler/backend/.../lower/UnitLocalsLowering.kt`, right after `ExpressionToStatementLowering` (Phases.kt): a non-null `Unit` local (not `lateinit`, not a `for` variable / iterator) is no Go variable. Its initializer runs as a statement where the declaration was (dropped when it has no effect), a read is the value `Unit`, a store `x = f()` is `f()`. The `Unit` result temporaries of the expression lowering go the same way, so TryShapes sees plain statements. The non-local `return` keeps its flag + result temporary (`_t1 = true; _t2 = v; return` in the func literal, `if _t1 { return _t2 }` after it); the `finally` is the literal's `defer`, so it runs on the return and on the normal exit (golden output).
- Q692 fell out: `TryShapes.tailOf` treats the `try` before a final `return Unit` of a function without a Go result as the tail, so `fun f() = tx { .. }` / `fun f(p: String) = forEachLine(p) { }` get the P-248 `defer` of the function. IrToGo: `Unit` as a statement is nothing (was `unsupported: GetObjectValue`); `return Unit` from a function with a result returns `struct{}{}` (was a bare `return`, which Go rejects); `println(u)` / `"$u"` of a `Unit` value print `kotlin.Unit` (fmt printed `{}`). The rest of Q692 (`return try { ..; if (c) throw e }` without `else`) is Kotlin's own rule.
- `tests/e2e/sql_dsl` `earlyReturn`: the trailing `1` is gone.
- Deviations: the fix is a lowering for every `Unit` local, not a change of the func-literal shape (the shape was already right once the local is gone). `stdlib/ext/fs/Fs.kt` header comment updated (Q692). The docs site needs no change (no page mentions Q698 / Q692); `docs/dialect.md`: `Unit` locals bullet in the inline section, the transaction and fs notes.
- Findings: Q717 (`Unit?` locals, `==` and `hashCode` of `Unit` stay diagnostics). Q692 and Q698 moved to `docs/close_questions.md`; P-291 lists Q692 in its scope, that part is done.
- Tests: golden `inline_unit_nonlocal_return` (new: `tx` in the middle of a String function and at the end of a Unit function, each with a non-local return and a normal exit; the expression body; a `Unit` block as `Any`; nested `tx` with a return from the inner one; a `forEachLine`-shaped user helper; `gokotlin.fs.forEachLine` and `writeAtomic` with a non-local return over a temporary directory), golden `unit_locals` (new: user `Unit` locals, `var` stores in a branch, `if` / `try` initializers, a captured `var`, a local in a lambda, a `Unit` local as `Any` and as a function result, printing and templates).
- Verification: `goldenTest -Pcase=inline_unit_nonlocal_return`, `-Pcase=unit_locals` pass; `e2eTest -Pcase=sql_dsl` pass; 76 goldens touching try/finally/inline/return/use/tail and all `*_dsl` cases (one per invocation) pass, plus 10 goldens that use `Unit` values (`codegen_papercuts`, `generics`, `export_suspend`, `run_blocking_main_value`, ...) pass; `:compiler:backend:test` pass; `:stdlib:checkStdlibExt` pass; `gofmt -l` / `go vet` clean on the new goldens. Full `goldenTest` left to the sentinel.
