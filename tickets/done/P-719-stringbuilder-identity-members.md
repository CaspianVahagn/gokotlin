# P-719 · `equals`, `hashCode`, sets and `is` of a `StringBuilder` are refused

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md (StringBuilder) |

## Goal
A `StringBuilder` behaves as any object without `equals`.

## Evidence
Found by P-718, 2026-12-27 (probe `/var/tmp/sentinel/p718/b`; the same with 0.20.0-alpha for the builder that is not nullable). `==` and `===` work since P-718.

```kotlin
data class D(val b: StringBuilder)          // call to kotlin.text.StringBuilder.hashCode has no Go mapping
val a = StringBuilder("a")
println(a.equals(a)); println(a.hashCode()) // diagnostics
println(setOf(a).size)                      // set element type kotlin.text.StringBuilder
val x: Any = a
println(x is StringBuilder); println(x as? StringBuilder) // diagnostics
```

## Scope
- in: `equals`, `hashCode` (identity), a data class with such a property (also `StringBuilder?`), set element and map key, `is` / `as` / `as?` of an `Any`
- out: —

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `equals` / `hashCode` of a `StringBuilder`, `ByteBuilder`, `Regex` and `Random` are `rt.Equals` / `rt.HashCode` of the pointer; `TypeMapper.identityKey` makes them Go map keys; `is` / `as` / `as?` / `when` assert on the pointer type (`switchOperand` wraps a concrete subject in `any`).
- Deviations: none.
- Findings: P-737 (`x is F` of an operand `F?`, classes of the program too).
- Verification: golden `string_builder_identity` (new; all of its output but `byteBuilders()` is that of the JVM), JVM comparison normal and `--prod`.
