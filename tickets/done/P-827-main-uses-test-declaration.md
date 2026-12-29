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
- [x] Test with the four kinds of declarations, also from a fixture
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-809 (2026-12-29); old.
- P-809 left one case open: a helper that only a test needs of a main declaration (key struct of a data class, `BoxAny`, a default-value function) is still written into the main file. Writing it into the test file is a possible later ticket.

## Completion note
2026-12-29.

- `TestBoundary` reports a main source that uses a test declaration before it compares the packages, with a message of its own. For a use from another package the old message sent the user to `src/testFixtures/kotlin`, which main sources do not see either.
- A file with a `@Test` function is a test in `src/main/kotlin` too, so the check also covers `gokt build`.
- **Constants.** fir2ir leaves only the value, so `Kit.NAME`, a `Char` or `const val MORE = LIMIT + 1` of a test compiled in main code. `ConstReferences.readsAcrossFiles` reads the uses from the FIR and hands them to the check as data. It replaces the back-reference that P-809 made in the IR for this error.
- A member of a companion is named as it is written, `Fake.MAX`, in the messages of this check.
- Test: `TestSourcesIndependenceTest`, 14 forms of use (functions, properties, constants, classes, references, types), each from a main source to the tests, from a main source to the fixtures and from a fixture to the tests, in the same package and in another one.
- Not reported, because nothing of it is in the Go: a `typealias` of a test, whose class is reported when it is a test's.
- Verification: see the note of P-820, the three tickets were verified together.
