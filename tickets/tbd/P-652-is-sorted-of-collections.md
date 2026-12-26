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
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
