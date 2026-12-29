# P-837 · A type test as the argument of an inline function

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.3 |
| Depends on | - |
| Route | major |
| Spec | docs/dialect.md (casts) |

## Goal
This prints `end` as on the JVM:

```kotlin
sealed interface Sh
class Sq : Sh
val sh: Sh = Sq()
inline fun smart(f: (Any?) -> Unit) { f(sh is Sq) }
fun early(): String { smart { if (it == 7) return "never" }; return "end" }
fun main() { println(early()) }
```
Today: "`is Sq` of a value of type `Sh`: `Sq` cannot be tested for or cast to at run time", which is not true either. With the test in a `val b: Any?` first it works.

## Scope
- in: the cause (the inlined parameter `it` is replaced by the test, and `== 7` compares a `Boolean` with an `Int`); other expressions in the same place (`a < b`, `a == b`, `!x`)

## Acceptance criteria
- [ ] Golden with the output of the JVM, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-826 (2026-12-29); also in 0.22.0-alpha.

## Completion note
