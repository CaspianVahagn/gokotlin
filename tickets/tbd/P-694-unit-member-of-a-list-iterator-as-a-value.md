# P-694 · `"${i.set(8)}"`: a `Unit` member of a list iterator as a value gives Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S2, 0.21.0-alpha |
| Depends on | - |
| Route | scout |
| Spec | CLAUDE.md (unsupported constructs give a diagnostic, never wrong Go) |

## Goal
A call of type `Unit` of a list iterator can stand where a value is wanted, as other `Unit` calls can.

## Evidence
Found while testing P-692; not caused by it (the same with a tree that has the merge 7d70afef and not P-692).
```kotlin
val i = mutableListOf(1, 2).listIterator(); i.next()
println("${i.set(8)}")   // Kotlin: kotlin.Unit
```
`gokt: internal error: the compiler generated Go that does not type-check`: `i.Set(8) (no value) used as value`. An older build refused it with a diagnostic (`value of type kotlin.Unit in a string template`).

## Scope
- in: `set`, `add` and `remove` of the list iterators, in a template, as an argument of type `Any?` and as the value of a `val`; look at the other `Unit` members of library interfaces
- out: -

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
