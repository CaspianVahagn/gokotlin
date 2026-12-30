# P-828 · `==` of two map entries is refused

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 or later |
| Depends on | P-812 |
| Route | major |
| Spec | docs/dialect.md (map entries), ADR-0021 |

## Goal
`==` and `!=` of two `Map.Entry` values work as on the JVM.

```kotlin
fun main() { val a = mapOf(1 to 2).entries.first(); val b = mapOf(1 to 2).entries.first(); println(a == b) } // JVM true
```
Today: ``unsupported: `==` / `!=` of `Map.Entry<Int, Int>` and `Map.Entry<Int, Int>` ``, without a way out.

## Scope
- in: `rt.Entry` already has `Equals`, so the branch that P-812 added for `IndexedValue` may take entries too; nullable entries
- in: the `===` refusal of an `IndexedValue` ends with a hint about `GoError`, which does not help: another text

## Acceptance criteria
- [x] Golden, same output as the JVM, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-812 (2026-12-29); old.

## Completion note

- Date: 2026-12-30
- `==` and `!=` of two `Map.Entry`, also nullable, are `rt.Equals(a, b)`, in the branch that P-812 made for `IndexedValue`.
- An entry whose type names an array at any depth (`Map.Entry<Int, IntArray>`) stays refused: `rt.Equals` would compare the arrays by their elements, Kotlin does by identity. The message names the way out, in a data class another one than elsewhere. Behind a type parameter or an `Any` the documented limit for arrays holds (`docs/dialect.md`, Arrays).
- `===` of an entry or an `IndexedValue`: the message says that it is copied and to use `==`. The hint about `GoError` only comes where a `GoError` is compared.
- Forms compared with the JVM: argument, nullable, generic, bounded, inlined, `Any`, wider value type, list, pair, data class, property, `when`, lambda, `equals`, `linkedMapOf`, elements of floats, enums, value classes, null and empty lists; an entry compared after a write to the map in `for`, `forEach`, `map`, `filter`, `any` and a sequence.
- Goldens `map_entry_equality`, `map_entry_equality_unsupported`; driver test in `HeaderLibraryRoundTripTest`.
- Deviations: none.
- Verification: the three tickets together, after the last change of the compiler: full `goldenTest` 1298 passed, 0 failed, no existing golden changed; `:compiler:backend:test` 60, `:compiler:driver:test` 360 (2 skipped), 0 failed. `compareJvm -Pseed=2`: 977 of 986 the same, 3 refused as documented, 0 refused without need, 6 different; the task reports the six as new, because `known.txt` has seed 1 only, and all six differ in the same way with the unchanged compiler. The new goldens have the output of JVM Kotlin 2.5.0, also with `--prod`. Not run: full `goldenProdTest`, `e2eTest`, `launcherCheck`, the sample projects.
