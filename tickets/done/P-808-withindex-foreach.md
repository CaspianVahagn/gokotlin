# P-808 · `xs.withIndex().forEach { (i, x) -> }` of a `List`

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | major |
| Spec | docs/dialect.md (`withIndex`) |

## Goal
The call compiles to the loop that `for ((i, x) in xs.withIndex())` gives. Today it is refused, and the message names the `for` loop as the way out.

## Scope
- in: `forEach` over `withIndex()` of lists, arrays and other iterables, with `(i, x)`, `(val value, val index)` and `it.index` / `it.value`
- in: say in the ticket which other calls on `withIndex()` (`map`, `filter`, `first`) stay refused, and check that each has a clear message
- out: `IndexedValue` as a value that is stored or passed on

## Deliverables
- `compiler/backend`; goldens

## Acceptance criteria
- [x] Same output as the JVM, no allocation per element
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by the compiler part of P-514 (2026-12-29); the same with 0.21.0-alpha.

## Completion note

- Date: 2026-12-29
- Summary: `xs.withIndex().forEach { (i, x) -> }` of a list is `for i, x := range xs`.
  - `ForLoopsLowering`: the refusal is gone. An element that the loop does not take apart itself (the inlined lambda of `forEach`, `for (e in xs.withIndex())`) is read by name, through the branch that P-514 made for `(val value, val index)`. The names of the lambda become those of the loop, also for arrays, sets and `m.entries.forEach { (k, v) -> }`, unless one hides a name of the source (`(1..x).withIndex().forEach { (i, x) -> }`).
  - `IterableSources.walkedAtOnce`, used by `ReturnableBlocks`: no list of the pairs for a receiver that is no plain value (`xs.map { }.withIndex()`, an `if`, a string), when the loop over it is the first thing that runs.
  - `CollectionChainFusion`: `xs.filter { }.withIndex().forEach { }` fuses only up to the `filter`; the loop of the `forEach` counts.
- Other calls on `withIndex()` of a list:
  - `any`, `all`, `none`, `count { }`, `sumOf`, `fold`, `associate` and `groupBy` with a lambda that has effects stopped with the same message; they compile now, through the same branch (golden `with_index_calls`).
  - `map`, `filter`, `first`, `find`, `last`, `joinToString`, `sortedBy`, `zip`, `take` and the others compiled before and do now. Those that are not one fused loop make the list `rt.WithIndex(xs)`.
  - Refused: what needs the pair as a key, `toSet()`, `toHashSet()`, `toMutableSet()`, `distinct()`, `union`, `intersect`, `subtract`, `associateWith { }`, `groupBy { it }`. The message names the way out (a data class of your own, or a field as the key); both are in `with_index_calls`.
  - Refused, about `IndexedValue` as a value and so out of scope: `==` of two pairs (the message has no way out), `filterIsInstance<IndexedValue<T>>()`, `copy(...)`, the constructor.
- Allocation: none per element. A pair is made, as a struct value, only where the lambda uses it as a whole. One list of the pairs is still made for `xs?.withIndex()?.forEach { }`, for a `val w = xs.withIndex()`, and for `xs.withIndex().filter { }.forEach { }`.
- Goldens: new `with_index_for_each`, `with_index_calls`, `with_index_set_unsupported`; outputs from JVM Kotlin 2.5.0. Changed: `map_entry_nested_loops.go` (`for k := range m` was `for key_6 := range m` with `k := key_6`).
- Deviations: none.
- Findings, all the same without this change, not fixed here: a loop variable that hides a variable of the loop's source, `for (x in 1..x)` (endless loop) and `for ((i, x) in i.withIndex())` (internal error); `var s = setOf(1); s.fold(run { s = setOf(9); 0 }) { }` over `s.withIndex()` or `m.values` walks the new value; `withIndex()` of a list is a copy for `map { }`, and has the `==` and `last { }` of a list.
- Verification: `goldenTest` 1212 passed, 0 failed; `:compiler:backend:test` 53 and `:compiler:driver:test` 344 run, 0 failed, 2 skipped; `:stdlib:checkStdlib` passed; `goldenProdTest` for the 2 new programs, `map_entry_nested_loops` and `destructuring_forms_loops`: passed. Probes compared with JVM Kotlin 2.5.0, normal and `--prod`. Not run: the full `goldenProdTest`, `e2eTest`, the sample projects.
