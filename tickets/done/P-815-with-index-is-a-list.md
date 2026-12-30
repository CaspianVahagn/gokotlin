# P-815 · `withIndex()` of a list is a list, not a lazy `Iterable`

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-812, P-814 |
| Route | major |
| Spec | docs/dialect.md (`withIndex`), ADR-0064 |

## Goal
Decide per difference: follow the JVM, or document it.

## Scope
- `val ml = mutableListOf(1, 2, 3); println(ml.withIndex().map { (i, x) -> if (i < 2) ml[i + 1] = 50; x })` prints `[1, 2, 3]`; the JVM prints `[1, 50, 50]`
- `xs.withIndex() == xs.withIndex()` is true; false on the JVM
- `withIndex().last { }` runs its predicate from the back
- `==` of two `IndexedValue`s is refused without a way out
- `for ((i, c) in "xy".withIndex())` walks an iterator, the `forEach` form is a plain `range`

## Acceptance criteria
- [x] Each point is fixed (compared with the JVM) or in `docs/dialect.md` and the CHANGELOG
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-808 (2026-12-29); the same with 0.21.0-alpha.

- From P-812 (2026-12-29): `==` of two `IndexedValue`s is done, strike it from the scope. To make a list lazy, remove the `List<T>.withIndex()` overload in `Collections.kt`; the conversion of P-821 should then give `rt.IndexedIterable(rt.SliceIterable(xs))`, `rt.PtrIterable` for a shared `MutableList` (not tried). `m.entries.withIndex()` and `String.withIndex()` hang on that overload, `IterableSources.indexed` / `walkedAtOnce` tell the forms apart by the parameter type, `CollectionChainFusion` has a row for lists only. Programs that use `xs.withIndex().size` or `[0]` compile today and would not any more: breaking.

## Completion note

- Date: 2026-12-29
- Decision per difference, each measured with JVM Kotlin 2.5.0:
  - a write during the walk, or between `val w = ml.withIndex()` and its walk: follows the JVM (was silently wrong). Also `add` and `remove` before the walk.
  - `==` of two results of `withIndex()`: `false`, follows the JVM. `last { }`, `lastOrNull { }`: from the front, follow the JVM.
  - `==` of two `IndexedValue`s: done by P-812. `for ((i, c) in "xy".withIndex())`: a plain `range`.
  - a structural change **during** the walk: the JVM throws `ConcurrentModificationException`, here the walk goes over the elements it saw at the start, as every `for` over a list. Documented in `docs/dialect.md`.
- Summary: the overload `List<T>.withIndex()` is gone, that of `Iterable<T>` takes lists too. What the overload gave for free is now done where it belongs: `CollectionChainFusion` fuses a chain that begins with the view of a list, `NullableRangeLowering` moves the null test of `xs?.withIndex()?.f { }` to `xs`, `MapViewLowering` (`LocalViews`) writes a local `val w = xs.withIndex()` that is only walked at each walk, and `MutableLists` keeps a list behind a pointer when a view of it is a value. `rt.IndexedIterable` has an iterator of its own for a list. New overloads `Iterable<T>.zip(other: List<R>)`, else `xs.withIndex().zip(ys)` would have walked `ys` with an iterator.
- Running time (constraint: not slower beyond noise, ±0.05): the Go of `for`, `forEach`, `map`, `filter { }.map { }`, `toList`, `fold`, `groupBy`, `onEach`, `any` and of a list written during the walk is **byte-identical** to before, so it cannot be slower. The forms with other Go, old and new in ns per element for a list of 1000, on a machine under load (identical Go varied by 0.62 to 1.25 in the same run, so ±0.05 is not shown for them): `maxBy` 3.5 and 0.7, `last { }` 2.3 and 0.9, a `val` walked once 2.7 and 0.4, twice 2.8 and 0.7, `?.withIndex()?.` 3.0 and 0.3, passed as an `Iterable` 8.0 and 3.6, `iterator()` 9.3 and 3.6, `sortedBy` 67 and 58, `zip` 5.6 and 3.5 (7.7 and 8.2 for a list of 10).
- Breaking: `size`, `[i]` and `List<IndexedValue<T>>` of the result, which kotlinc refuses too.
- Golden: `with_index_lazy`, output from the JVM.
- Deviations: none.
- Verification, on the merge with P-826, P-827, P-820, P-829, P-832 and 0.22.1-alpha (P-830 and P-815 together): full `goldenTest` 1272 passed, 0 failed; full `goldenProdTest` 1257 passed, 0 failed, 15 skipped (export and library cases); `:compiler:backend:test` 60, `:compiler:driver:test` 359 (2 skipped), `:compiler:frontend-bridge:test` 98, 0 failed; `:stdlib:checkStdlib` passed; in `rt` `gofmt`, `go vet` and `go test ./...`. `compareJvm` with 1000 programs: 969 of 990 the same (911 in 0.22.1-alpha), nothing new but `s1p0789`, which is in `known.txt` as `in-order`. `launcherSync` changed nothing in `gokt/` (before the merge). Not run: `e2eTest`, `launcherCheck`, the sample projects.
- Open: the measurement on a quiet machine for the forms whose Go changed (above); the load was never low enough on 2026-12-29.
- Quiet machine, 2026-12-30, time new/old of `xs.withIndex()` for 10 and 1000 elements: `sortedBy` 0.84 and 0.99, passed as `Iterable` 0.79 and 0.77, a loop the same Go. `zip` was 1.20 for 10 elements, because the result grew: it reserves its room now (`Iterable.zip(List)`), about 0.7 and 0.45.
- After the ticket: `for ((n, e) in E.entries.withIndex())` had got a counter in place of the index of `range` (found with 3d-transform); golden `enum_entries_with_index`.
