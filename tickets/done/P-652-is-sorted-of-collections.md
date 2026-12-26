# P-652 · `isSorted*` / `allEqual*` of `Iterable` and `Sequence`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib), 0.21.0-alpha |
| Depends on | P-610 |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
They exist as in Kotlin 2.4; `ArraySorting.kt` has the array forms.

## Evidence
2026-12-26, found while doing P-610: `listOf(1, 2).isSorted()` is `Unresolved reference`.

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: `IterableSorting.kt` and `SequenceSorting.kt` in the stdlib, one pass without `toList`. `allEqual` / `allEqualBy` carry `@ExperimentalStdlibApi` as in Kotlin, now also those of arrays (P-610). Golden `iterable_sorting`.
- Deviations from ticket/spec: `allEqualBy` with a `Double` key compares by Go `==` (P-650), as of arrays.
- Findings / open questions added: none
- Verification: golden `iterable_sorting`; probe SAME and SAME-PROD with JVM Kotlin; the opt-in error matches the JVM's.
