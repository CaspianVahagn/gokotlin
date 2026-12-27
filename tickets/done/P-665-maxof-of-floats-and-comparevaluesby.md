# P-665 · Missing: `maxOf(1f, 2f, 3f)`, `maxOf { }` with a `Float`, `compareValuesBy`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib), 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
The functions exist as in Kotlin.

## Evidence
Found by P-650, 2026-12-26. `maxOf` / `minOf` of three `Float` has no applicable candidate; `xs.maxOf { it }` / `minOf { it }` of a `List<Float>` is an overload ambiguity (only `Int`, `Long` and `Double` selectors exist); `compareValuesBy(a, b) { }` is unresolved.

## Acceptance criteria
- [x] A golden with the output of JVM Kotlin, with NaN and both zeros for the `Float` functions
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-27.

- `maxOf` / `minOf` of three `Float`; `maxOf { }`, `minOf { }`, `maxOfOrNull { }`, `minOfOrNull { }` with a `Float` on lists, iterables, arrays, sequences, maps and strings; `compareValuesBy` with one, two, three or a `vararg` of selectors and with a comparator.
- The `Double` and `Float` copies of `minBy`, `maxBy` and their `OrNull` forms are gone (32 functions, in `Aggregates.kt`, `Iterables.kt`, `ArrayFunctions.kt`, `Sequences.kt`: with only those of `Aggregates.kt` removed, the ones of `Iterable` could compete for a list). The generic function gives the same Go since P-650: the generated functions of `min_by_of_doubles_and_floats` were compared before and after.

Still missing: `maxOf { }` with another `Comparable`, `maxOf` of four values: P-669. Goldens `max_of_floats_and_compare_values_by`, `min_by_of_doubles_and_floats`.
