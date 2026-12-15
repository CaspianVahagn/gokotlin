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
- [ ] golden `stdlib_primitive_array_ops` (new) and extensions of existing collection goldens; Go is a loop without closures.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-335, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).
