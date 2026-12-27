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
- [ ] Goldens with the output of JVM Kotlin (no hash values printed), or a diagnostic golden for the second
- [ ] Definition of Done (CLAUDE.md) satisfied
