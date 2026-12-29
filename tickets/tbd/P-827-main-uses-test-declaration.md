# P-827 · A main source that uses a test declaration of its own package is an internal error

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 or later |
| Depends on | P-809 |
| Route | scout |
| Spec | docs/dialect.md (Testing) |

## Goal
`gokt test` reports the use at the `.kt` line of the main source. Main sources do not see test sources.

```kotlin
// src/main/kotlin/lib/Lib.kt
package lib
fun main() { println(helper()) }
// src/test/kotlin/lib/LibTest.kt
package lib
fun helper(): Int = 4
```
`gokt test` today: `internal error: the compiler generated Go that does not type-check ... undefined: Helper`. `gokt build` says `Unresolved reference 'helper'`.

## Scope
- in: `TestBoundary` returns early when both files are in one Go package; it should report a main file there, as it does for fixtures
- in: functions, properties, constants, classes

## Acceptance criteria
- [ ] Test with the four kinds of declarations, also from a fixture
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-809 (2026-12-29); old.
- P-809 left one case open: a helper that only a test needs of a main declaration (key struct of a data class, `BoxAny`, a default-value function) is still written into the main file. Writing it into the test file is a possible later ticket.

## Completion note
