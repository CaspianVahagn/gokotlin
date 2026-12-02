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
- [ ] golden cases `string_compare`, `set_operations`, `map_iteration_api`, `sort_descending`; output as Kotlin/JVM (map/set order only via sorted forms)
- [ ] Q205 Q206 Q207 dispositioned; `docs/dialect.md`; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
