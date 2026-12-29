# P-814 · A view (`withIndex()`, `m.values`) reads its `var` too late

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-808 |
| Route | major |
| Spec | ADR-0064, docs/dialect.md (evaluation order) |

## Goal
**Silently wrong.** The receiver is read before the other arguments run, as in Kotlin:

```kotlin
fun main() { var s = setOf(1); println(s.withIndex().fold(run { s = setOf(9); 0 }) { a, (_, x) -> a + x }) } // JVM 1, ours 9
```

## Scope
- in: also `arr.withIndex()`, `m.values`, `m.keys`, `m.entries`, ranges with a `var` bound; plain `s.fold` is right
- in: place: `spillOperands(everyVar = uses > 1)` in `ReturnableBlocks`
- in: no temporary where nothing runs between the read and the loop

## Acceptance criteria
- [x] Same output as the JVM, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied: all but the docs site, whose text is in the report

## Notes
- Found by P-808 (2026-12-29); the same with 0.21.0-alpha.

## Completion note

- Date: 2026-12-29
- Cause: `ReturnableBlocks` puts a view or a range in the place of the inlined parameter. An operand that is a plain read of a local `var` stayed as it was, so it was read where the loop starts, after the other arguments. Only a parameter that the callee uses twice had a temporary.
- Summary: `spillOperands` holds a local in `_t<n>` when something may change it between the call and a read of the parameter: an operand to its right (`n..next()`), an argument, or the body before the loop.
  - `Effects.readAfterChange` decides it: an assignment of the local, or a call that may run code when a lambda, a local function, an object or a pointer can write the local. It is the former `readAfterCall` of `ExpressionToStatementLowering`, which uses it too. New in it: assignments, and the end of a `try` or of an inlined block that a branch leaves early (`return@run`).
  - No temporary where nothing can change the local before the loop, and none for a view whose loop body assigns it (Go evaluates the operand of `range` once).
- Goldens: new `view_reads_var_first`, `view_reads_var_in_place` (no temporary; outputs from JVM Kotlin 2.5.0), `view_reads_addressed` (`ptr(x)` and `sscan`; output written by hand). No existing golden changed.
- Deviations: none.
- Findings, the same without this change, not fixed here: `withIndex()` of a local `val vs = m.values` is an internal error; `t.indices.fold(...)` of a `String` in a `var` is refused with a message about a range that the user did not write; `run { n = 2; 3 } in 1..n` is `false` on the JVM, which reads `n` after the left side there, and `true` here.
- Verification: full `goldenTest` 1244 passed, 0 failed; full `goldenProdTest`: 1229 passed, 0 failed, 15 skipped; `:compiler:backend:test` 53 and `:compiler:driver:test` 345 run, 0 failed, 2 skipped; `:stdlib:checkStdlib` passed. Probes with about 200 lines of output equal JVM Kotlin 2.5.0, normal and `--prod`. Not run: `e2eTest`, `launcherCheck`, the sample projects, a benchmark.
