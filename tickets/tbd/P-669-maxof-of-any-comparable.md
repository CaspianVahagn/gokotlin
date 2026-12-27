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
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
