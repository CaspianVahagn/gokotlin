# P-666 · A discarded read of a `lateinit` local does not throw

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
A read of a `lateinit` variable that is not set throws `UninitializedPropertyAccessException`, also where its value is not used.

## Evidence
Found by P-663, 2026-12-26; the same in 0.20.0-alpha. **Silently wrong.**

```kotlin
inline fun <T> late(f: () -> T): String = if (f() is String) "s" else "o"
fun main() {
    lateinit var s: String
    try { println(late { s }) } catch (e: Exception) { println("not set") } // prints s, the JVM: not set
    try { s; println("none") } catch (e: Exception) { println("not set") }  // prints none, the JVM: not set
}
```

`val u = s` with an unread `u` throws, as it should. The statement printer drops a read of a variable as an expression without an effect.

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin: the two lines above, a `lateinit` property of a class and of a file
- [ ] Definition of Done (CLAUDE.md) satisfied
