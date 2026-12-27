# P-700 · `for` over a `Long` range that ends at `MAX_VALUE` (or `MIN_VALUE`) never ends

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
A counting loop over a `Long` range ends where Kotlin ends it, also at the last value of the type.

## Evidence
Found by the triage of Q44 and Q209, 2026-12-27. **Silently wrong.**

```kotlin
fun end() = Long.MAX_VALUE
var n = 0
for (i in (end() - 2)..end()) { n++; if (n > 5) break }
println(n) // JVM 3, gokt 6
```

The same with the constant end `Long.MAX_VALUE`, with `step 2`, with a range kept in a `val`, and with `downTo Long.MIN_VALUE`. `(end() - 2..end()).toList()` does not return (JVM `[9223372036854775805, 9223372036854775806, 9223372036854775807]`). `Int` is 64 bit, so `Int` ranges to `Int.MAX_VALUE` have the same loop.

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin: `for` over `..`, `downTo`, `step` at both ends of `Long`, `toList()` and `count()` of such a range
- [ ] The Go of a loop whose end is known to be smaller is as before
- [ ] Definition of Done (CLAUDE.md) satisfied
