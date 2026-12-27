# P-757 · Silently wrong: two arrays in an `Any` are equal keys and list elements when their content is

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/adr/0068-any-pass-through-not-type-guessing.md (point 1) |

## Goal
An array in an `Any` is equal to itself only, as on the JVM, or the difference is documented or reported.

## Evidence
Found by P-755, while running the ways out of its message; the same before it:

```kotlin
val a = arrayOf(1)
println(linkedSetOf<Any>(a, arrayOf(1)).size)                  // JVM 2, Go 1
val xs = listOf<Any>(a, arrayOf(1))                            // a `!in` / `add` loop over a list: JVM 2, Go 1
```

An array and a list are both a Go slice (ADR-0068, Context).

## Scope
- in: `rt.Equals` / `rt.HashCode` of arrays held as `Any`
- out: other `Any` differences (Q669, Q904)

## Acceptance criteria
- [ ] The result of JVM Kotlin, or an owner decision (Won't fix in CHANGELOG.md)
- [ ] Definition of Done (CLAUDE.md) satisfied
