# P-725 · `+` of a `String?` (`e.message + "!"`) is refused

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`operator fun String?.plus(other: Any?): String` of the Kotlin stdlib exists.

## Evidence
Found by the review of P-706, 2026-12-27 (probe `/var/tmp/sentinel/p725/a`):

```kotlin
try { error("m") } catch (e: Exception) { println(e.message + "?") }   // error: Operator call is prohibited on a nullable receiver of type 'String?'.
var v: String? = null; v += "z"; println(v)                            // Kotlin: nullz
```

Kotlin prints `null` for a null operand on either side. `KProperty1.get` (`Person::name.get(p)`) is an unresolved reference as well; `Person::name(p)` works.

## Scope
- in: `String?.plus` with every form (`+`, `+=`, `.plus()`, chains, a `String` to the left, constants); a known non-null operand stays plain Go `+`; the order of effects in a chain (P-692, P-693); `get` / `invoke` of a property reference if it is little work, else a question
- out: —

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, normal and `--prod`
- [x] The Go of existing `+` chains is unchanged
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `String?.plus` in `stdlib/src/kotlin/Standard.kt`; `lower/NullablePlusLowering.kt` (before the inliners) writes the call as a string template. `KProperty0.get` / `KProperty1.get` are declared and are the `invoke` of the reference (`PropertyReferenceLowering`). Golden `nullable_string_plus`.
- Deviations: `set` / `name` of a property reference stay unsupported.
- Findings: none.
- Verification: golden with the output of JVM Kotlin (also `--prod`); the 456 other goldens with a `+` or `+=` unchanged but `enum_entry_tostring` (stale after the merge of P-703/P-705, updated).
