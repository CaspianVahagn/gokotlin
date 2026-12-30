# P-855 · A nullable `Pair` in a top-level property

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.4 |
| Depends on | - |
| Route | major |
| Spec | compiler/backend |

## Goal
This compiles, as the same code with a local does:

## Scope
```kotlin
fun one() = 1
val i = one()
val p = i to "a"
val pN: Pair<Int, String>? = if (i == 1) p else null
fun main() { println(pN) }
```
Today an internal error, `multiple-value ... in single-value context`.

- in: `Triple`, an entry, an `IndexedValue`, `when`, elvis; a companion object

## Acceptance criteria
- [ ] golden with the output of JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by the agent of P-828 (2026-12-30); not new in 0.22.3.
