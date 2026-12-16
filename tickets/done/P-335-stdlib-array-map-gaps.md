# P-335 · Stdlib gaps over arrays and maps (MK-25, MK-15, MK-14, MK-16, MK-10, MK-09)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | scout (stdlib, inline first) |
| Spec | docs/dialect.md (collections, strings) |

## Goal
The common Kotlin operations goktmark reached for resolve and compile to plain Go loops.

## Scope
- in: `ByteArray` (and other primitive arrays) `all/any/none/count/forEach/indexOfFirst/contains/lastIndex`; `IntArray.contains` / `x in intArray` (MK-15); `MutableCollection.addAll(Array)`; `k in map` (`Map.contains`); `Collection<Int>.sum()`; `emptyArray()` (MK-14); `HashMap(map)` / `LinkedHashMap(map)` copy constructors (MK-16); `StringBuilder.length` (MK-10); `===` on `ByteArray` (MK-09, identity of the backing array: `unsafe.SliceData` equality + len, or report). Inline stdlib in Kotlin as `for _, b := range bs` loops.
- out: —

## Acceptance criteria
- [x] golden `stdlib_primitive_array_ops` (new) and extensions of existing collection goldens; Go is a loop without closures.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-335, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

## Completion note (2026-12-16)
- Summary: nothing of the scope resolved before (probe: every item failed to resolve; `===` of arrays was a diagnostic). Added: all eight primitive arrays `any/none/all/count` (with and without predicate), `forEach`, `forEachIndexed`, `indexOfFirst`, `contains` (`x in a`), `lastIndex` (also `Array<*>`), as inline `asList()` forms (plain `for range` loops, `slices.Contains` for `contains`); `MutableList/MutableSet.addAll(Array)`; `Map.contains` (`k in m`); `Collection<Int/Long/Double>.sum()` and `Set<...>.sum()` (a `Set` is no `Collection` in Go, so a separate overload); `emptyArray<T>()`; `HashMap(map)` / `LinkedHashMap(map)` (`maps.Clone`); `StringBuilder.length` (`Len()`, bytes); `a === b` / `!==` of two arrays is `rt.SameArray` (`unsafe.SliceData` + len), IrToGo `operator`.
- Deviations: `LinkedHashMap(map)` keeps no insertion order (LinkedHashMap is the plain Go map, Q197/D14), the brief's "order preserved" cannot hold; `addAll(array)` returns Unit (as the set forms, Q63).
- Findings: Q803 (empty arrays / views under `===`).
- goktmark (not edited): remove the MK-25, MK-15, MK-14, MK-16, MK-10, MK-09 workarounds, README rows, run `scripts/parity.sh`.
- Verification: `goldenTest -Pcase=stdlib_primitive_array_ops` (new) PASS; array_api, array_api_2, array_collection_ops, bytearray_any_boundary, bytearray_view, collections_map_set, map_iteration_api, go_arrays, collection_sumof, sumof_overloads, string_builder, stringbuilder_chain, stdlib_string_builder_gaps PASS; `:stdlib:checkStdlib` PASS; `launcherCheck` PASS; rt gofmt/vet/`go test -run SameArray` PASS.
