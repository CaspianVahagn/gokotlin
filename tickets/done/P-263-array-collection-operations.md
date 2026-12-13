# P-263 · `Array` (a `vararg` parameter) has no `map` / `filter` / `forEach` / `any` … (GK-103)

| Field | Value |
|---|---|
| Stage / WP | genki findings P8 (2026-12-12) |
| Depends on | — |
| Route | scout |
| Spec | `stdlib/src/kotlin/Array.kt`, `stdlib/src/kotlin/collections/*.kt`; docs/dialect.md (arrays, collections); genki `docs/gokotlin-findings.md` GK-103 |

> Verified 2026-12-13: reproduced on v0.7.0-alpha in a scratch project; common (`vararg.map`).

## Goal
The `List` operations that Kotlin/JVM offers on `Array<out T>` resolve on arrays and `vararg` parameters, returning a `List` as in Kotlin.

## Scope
- in: on `Array<out T>`: `map`, `mapIndexed`, `mapNotNull`, `filter`, `filterNot`, `filterNotNull`, `forEach`, `forEachIndexed`, `any`, `all`, `none`, `count`, `find`, `firstOrNull`, `lastOrNull`, `indexOf`, `contains` / `in`, `sumOf`, `associate*`, `groupBy`, `flatMap`, `sortedBy`, `toSet`, `toMutableList`, `reversed` (check which exist; add the missing ones); `inline` with the same Go shape as the `List` versions (a Go `for range` over the slice, no copy to a list first).
- out: the primitive arrays (`IntArray`, `ByteArray`, …) beyond what already exists: list them in a Q row if missing; `Array + Array` (Q592).

## Acceptance criteria
- [ ] golden `array_collection_ops`: each function on a `vararg String` and an `arrayOf(...)`, empty and non-empty; the Go loops over the slice directly
- [ ] the generated Go of existing `List` goldens unchanged (no new overload ambiguity)
- [ ] `docs/dialect.md` updated; genki's `// GK-103` workaround (`PanelsTest.kt` `seqOf`) noted as removable
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Today `toList`, `drop`, `take`, `first`, `last`, `joinToString` exist on `Array`. Watch the K2 resolution between an `Iterable<T>` extension and a new `Array<out T>` one for the same call on a `List` (they cannot clash, `Array` is not `Iterable`).

## Completion note
- Date: 2026-12-13
- Summary: `stdlib/src/kotlin/Array.kt` got the `List` operations on `Array<out T>` (map, mapIndexed, mapNotNull, filter, filterNot, forEach, forEachIndexed, any, none, all, count, find, firstOrNull / lastOrNull with a predicate, sumOf (Int / Long / Double), associate, associateBy, associateWith, groupBy, flatMap, sortedBy, toSet, toMutableList, reversed), each `asList().<op>(...)`. `contains`, `indexOf` and `lastIndexOf` changed their receiver from `Array<T>` to `Array<out T>` (same intrinsics) so `x in xs` works on a `vararg`; `filterNotNull` already existed. The Go is a `for range` over the slice (`for _, it := range xs`), no copy and no leftover call; `xs.filter { }.map { }` is two loops (no fusion from an array). Golden `array_collection_ops` (vararg and `arrayOf`, empty and non-empty; `.out` checked by hand against Kotlin).
- Deviations: none. Primitive arrays: Q664. `docs/dialect.md` (arrays paragraph) updated.
- genki: the `// GK-103` workaround (`seqOf` in `PanelsTest.kt`) is removable.
- Verification: `goldenTest -Pcase=array_collection_ops` pass; `:stdlib:checkStdlib` pass; array_api, array_api_2, array_filter_not_null, array_is_empty, array_slice_ops, nullable_arrays, collections_core, collection_transforms pass without -PupdateGolden.
