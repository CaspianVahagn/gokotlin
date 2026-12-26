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
- [ ] A golden with the output of JVM Kotlin, with NaN and both zeros for the `Float` functions
- [ ] Definition of Done (CLAUDE.md) satisfied
