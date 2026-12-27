# P-770 · `AutoCloseable { }` is unsupported; a data class with a `Comparator` property is a diagnostic about `Comparator.hashCode`

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | - |
| Route | scout |
| Spec | docs/dialect.md (`use`, data classes) |

## Goal
Both work as in Kotlin, or the second has a message that names the property and a way out.

## Evidence
Found by P-765 (2026-12-27). `AutoCloseable { println("closed") }.use { }` (the function of the Kotlin stdlib that makes one from a lambda) is unsupported. `data class S(val by: Comparator<Int>)` reports `Comparator.hashCode has no Go mapping`; on the JVM the property is compared and hashed by identity, as a function-typed property of a data class is (see how that one is handled).

## Acceptance criteria
- [x] Goldens with the output of JVM Kotlin (no hash values printed), or a diagnostic golden for the second
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `AutoCloseable { }` is a stdlib intrinsic over `rt.NewAutoCloseable` (a pointer: equal to itself only). A data class with a function, `Comparator` or `AutoCloseable` / `Closeable` property stays unsupported, as a function property was; one report at the property with a way out.
- Deviations from ticket/spec: the property is not supported: an adapter or a bound reference is a new Go value, so identity would be silently wrong in places.
- Findings: none.
- Verification: goldens `auto_closeable_lambda` (output of JVM Kotlin), `data_class_identity_property_unsupported`; the way out compared with JVM Kotlin, normal and `--prod`.
