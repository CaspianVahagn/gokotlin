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
- [x] Golden with the output of the JVM, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-826 (2026-12-29); also in 0.22.0-alpha.

## Completion note

- Date: 2026-12-30
- The program of the ticket compiled already: P-833 (0.22.2-alpha) made a type test as a statement compile, which is what the decided `sh is Sq == 7` leaves behind. The golden holds it now.
- What was left, found with a matrix of 41 kinds of value on both sides of an inlined `x == y`: a `Pair`, `Triple`, `IndexedValue`, `Map.Entry`, `StringBuilder`, `Unit` or array against a primitive is decided as `false` (`InlinedConstantConditions.OWN_KIND`; the other order was already), and every other pair of two unrelated classes is `rt.Equals` of both as an `Any`, as in a function that is not inline (`IrToGo.equalityAsAny`). They were refused.
- 1680 pairs (all but function against function; arrays apart), each with `==` and `!=`: 1678 as on the JVM, two differ with the unchanged compiler too (a null `Any?` against a null `List<Int>?`, also without `inline`; reported as a finding).
- Still a diagnostic: two arrays, an array against another type that is no primitive, two function values, `===` of values.
- Golden `inlined_equality_as_any`; driver test in `HeaderLibraryRoundTripTest`.
- Deviations: none.
- Verification: the three tickets together, after the last change of the compiler: full `goldenTest` 1298 passed, 0 failed, no existing golden changed; `:compiler:backend:test` 60, `:compiler:driver:test` 360 (2 skipped), 0 failed. `compareJvm -Pseed=2`: 977 of 986 the same, 3 refused as documented, 0 refused without need, 6 different; the task reports the six as new, because `known.txt` has seed 1 only, and all six differ in the same way with the unchanged compiler. The new goldens have the output of JVM Kotlin 2.5.0, also with `--prod`. Not run: full `goldenProdTest`, `e2eTest`, `launcherCheck`, the sample projects.
