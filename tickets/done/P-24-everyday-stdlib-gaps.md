# P-24 · Everyday stdlib and operator gaps (Q205 Q206 Q207)

| Field | Value |
|---|---|
| Stage / WP | S2 (plan), post-POC; found in the P-22 review, 2026-12-02 |
| Depends on | P-22 |
| Route | scout |
| Spec | docs/open-questions.md Q205 Q206 Q207; docs/dialect.md "Strings", "Collections" |

## Goal
The basic calls a first program uses compile: string comparison, `compareTo`, `isNotEmpty`, `toSet`, `filter` on sets, `entries`, `forEach` on maps, descending sorts.

## Scope
- in: Q205 `"a" < "b"`, `String.compareTo`, `1.compareTo(2)` as a call, a `Comparable` class comparing by a `String` key; array `===`
- in: Q206 `List<Double>.sorted()` puts NaN last as Kotlin (same as the array forms)
- in: Q207 `Set.toList()`, `Map.entries`, `Map.forEach`, `sortedDescending`, array `reverse` / `sortDescending` / `min` / `max`; `String.isNotEmpty` / `isBlank` / `isNotBlank`; `List.toSet`, `Set.filter` / `map` / `any` / `all` (the `Iterable` operations on sets); `toSortedMap` only if a representation fits (else a Q note)
- in: a sweep: list the `kotlin.collections` / `kotlin.text` functions a typical small program uses that are still unresolved, add the cheap ones (inline), record the rest in one Q row
- out: ordered maps (owner decision Q197: Go maps stay)

## Acceptance criteria
- [x] golden cases `string_compare`, `set_operations`, `map_iteration_api`, `sort_descending`; output as Kotlin/JVM (map/set order only via sorted forms)
- [x] Q205 Q206 Q207 dispositioned; `docs/dialect.md`; Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-02
- Summary: `String` `<` / `compareTo` (`rt.CompareStrings`, the JVM value) and explicit `compareTo` of primitives (`cmp.Compare`; `rt.Compare` for Double / Float; difference for Byte / Short / Char) in `Builtins.kt` / `Operators.kt`; `List<Double|Float>.sorted()` via `rt.Sorted` (NaN last), `sortedDescending`, array `reverse` / `sortDescending` / `min` / `max` (`Array.kt`, `rt/arrays.go`); `Set` operations, `List.toSet`, `Map.entries` (a `List`, `rt.Entries`), `Map.forEach`, `Map.values` `toList` / `sorted`, `String.isNotEmpty` / `isNotBlank` / `toCharArray`; sweep additions in `collections/Everyday.kt` (`isNotEmpty`, `toList`, `toMutableList`, `getOrNull`, `takeWhile`, `filterIndexed`, `maxOf` / `minOf`, `sumOf` of sets) and `comparisons/Comparisons.kt`. Golden cases `string_compare`, `set_operations`, `map_iteration_api`, `sort_descending`, `everyday_calls`. `CallLoweringTest` used `String.compareTo` as its unsupported call: it uses `IntArray.equals` now.
- Deviations from ticket/spec (+ ADR link): `Map.entries` is a `List<Map.Entry>` (a Go map key must be comparable); array `===` not supported (no sound Go form), both Q208. No ADR.
- Findings / open questions added to docs/open-questions.md: Q208 (Q205-Q207 resolved)
- Verification: `./gradlew check :cli:test e2eTest` green (189 golden cases, no existing `.go` changed); `(cd rt && go vet ./... && go test ./...)` green.
