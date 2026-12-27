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
- [x] Golden with the output of JVM Kotlin: the two lines above, a `lateinit` property of a class and of a file
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-27.

- A read of a `lateinit` local is a read that can throw: `isPlainRead` / `isLateinitRead` (`lower/LowerUtil.kt`) are asked wherever a pass took any variable read for a value without an effect (discarded statements, unread temporaries, dropped arguments of inlined functions, components of a destructuring, the subject of a `when`, folded type and null tests). A discarded read is the statement `s.Get("s")`; properties, top-level and member, were right in most places and are covered by the same goldens.
- A compiler temporary that nobody reads is evaluated for its effect only. `f() ?: "a"` as a statement was `declared and not used` in Go before.
- One existing golden had the bug as its expectation: `inlined_type_tests_classes`, `println(late { s })` was `_ = s`, now `s.Get("s")`.
- Goldens `lateinit_discarded_read`, `lateinit_discarded_read_places`; the output is JVM Kotlin's.
- Found: P-695 (`a() && b()` as a statement is refused).
