# P-704 · `a == b` with a null `b` does not call the `equals` of `a`

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
The `equals` of the program is called for a null right operand as on the JVM.

## Evidence
Found by P-668, 2026-12-27. The JVM compiles `a == b` to `a?.equals(b) ?: (b === null)`, so `equals(null)` of the program runs when `b` is a value that is null; gokt answers `false` without the call (`rt.EqualsRef`, `rt.Equals`, and `x == nil` for an inlined parameter that was given `null`).

```kotlin
class E { override fun equals(other: Any?): Boolean { println("equals $other"); return false } ; override fun hashCode() = 0 }
inline fun <T> eq(a: T, b: T) = a == b
eq<Any?>(E(), null) // JVM prints "equals null" and false, gokt false
```

Seen only by an `equals` with an effect, or one that is `true` for null (against its contract). A comparison with the constant `null` written in the source calls nothing on both.

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, or the owner decides that it stays (CHANGELOG, Won't fix)
- [ ] Definition of Done (CLAUDE.md) satisfied
