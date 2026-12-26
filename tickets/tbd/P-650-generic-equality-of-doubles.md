# P-650 · `==` of a type parameter that is a `Double`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib), 0.21.0-alpha |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`a == b` of a generic value compares a `Double` / `Float` as Kotlin's `equals` does (NaN equals NaN, -0.0 is not 0.0).

## Evidence
2026-12-26, found while doing P-610: `inline fun <T> eq(a: T, b: T) = a == b; println(eq(Double.NaN, Double.NaN))` prints `true` on the JVM, `false` in gokotlin, without a message. `contains` of a list of NaN agrees. P-610 works around it for `Array<Double>.allEqual` with an overload; `allEqualBy` with a `Double` key is affected.

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
