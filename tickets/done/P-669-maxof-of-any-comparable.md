# P-669 · Missing: `maxOf { }` with a `String`, `maxOf` of three or more values

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib), 0.21.0-alpha |
| Depends on | P-665 |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
`maxOf` and `minOf` take every `Comparable` and any number of values, as in Kotlin.

## Evidence
Found by P-665, 2026-12-26. These do not compile:
- `maxOf("a", "b", "c")`, `maxOf(a, b, c)` of three `Short` or `Byte` (no applicable candidate);
- `maxOf(1, 2, 3, 4)`, `maxOf(1.0, 2.0, 3.0, 4.0)` (the `vararg` forms);
- `listOf("b", "a").maxOf { it }`, `minOf { it.length.toShort() }`, `sequenceOf("b", "a").maxOfOrNull { it }` (overload ambiguity: only `Int`, `Long`, `Double` and `Float` selectors exist).

## Scope
- in: a generic `R : Comparable<R>` selector and the three-value and `vararg` forms; whether the generic one replaces the four copies per receiver without a change of the Go or its speed (P-665 did so for `minBy` / `maxBy`; `maxOf` of a `Double` has another rule: NaN if any value is NaN)

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-27.

- The selector forms are Kotlin's own set: a generic `R : Comparable<R>`, a `Double` and a `Float`. The generic one replaces the `Int` and `Long` copies of every receiver (P-650 made its comparison of a number the plain `>`): the Go of the existing goldens is unchanged.
- `maxOf` / `minOf` of three `Short` or `Byte`, of three of any `Comparable`, of a `vararg` of any type, also with a comparator. Four numbers have an overload of their own that Kotlin does not have, so that `maxOf(1, 2, 3, 4)` is Go's `max(1, 2, 3, 4)`; more are a loop.
- Added where they were missing: `minOfOrNull` of a map, `maxOfOrNull` / `minOfOrNull` of a string.
- One existing golden changed: `map_entry_list_live`, a column number in a `//line` that comes from a file of the standard library.
- Golden `max_of_comparables`; the output is JVM Kotlin's.
