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
- [x] Golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: the iterator calls compile since P-662 (`hasNoValue`), which the tree of the evidence did not have; nothing to change for them. Looking at the other `Unit` members found one silently wrong value: `MutableList.add(index, element)` took the value `true` of `add(element)` (`formKey` in `ExpressionToStatementLowering` matched the name alone). A member without a result now gives `Unit`.
- Deviations: `StringBuilder.clear()` returns the builder in Kotlin, not `Unit`; its value stays the diagnostic of Q63.
- Findings: none.
- Verification: golden `unit_members_as_values` (output of JVM Kotlin, normal and --prod), the goldens with `add(index, ...)`, `listIterator` or `Unit`.
