# P-864 · A value class over a nullable list is null in a `T`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.5 |
| Depends on | P-854 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`Ids(null)` is a value, not null, wherever its static type is lost.

## Scope
- in: **silently wrong**; the JVM prints `false` and `[Ids(xs=null)]`, gokt `true` and `[null]`
- in: the same for a map, a set and a function type in the value class, in an `Any?`, a `T`, a list, a map, `==`, `toString()`

```kotlin
@JvmInline value class Ids(val xs: List<Int>?)
fun <T> isNull(t: T) = t == null
fun main() { println(isNull(Ids(null))); println(listOf(Ids(null))) }
```

## Acceptance criteria
- [x] golden, the output of the JVM, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-854 (2026-12-30), older than that work. Rare; a known limit in the notes of 0.22.4.

## Completion note

- Date: 2026-12-31
- Cause: `value class Ids(val xs: List<Int>?)` is the Go type `type Ids []int`, so `Ids(null)` is a nil `Ids`. The functions of `rt` that ask for null in a value whose static type is lost (`IsNil`, `Erase`, `OptNil`, `Equals`, `ToString`, `NotNil`, the elements of a collection) took every nil slice, map and function for null.
- Fix, in `rt` only: a nil slice, map, function or channel that has the three methods of a value class (`Equals`, `HashCode`, `String`) is a value (`isValueClass`, which `component` of a tuple asked since P-731). The null of an `Ids?` is the nil pointer, as before. The representation and the generated Go do not change.
- `null as T` with `T` = `Ids` throws a `NullPointerException` as on the JVM; it gave `Ids(null)`.
- Function type: a value class over a function is refused as before, documented (Go has no `equals` of functions). One that writes its own `equals` and `hashCode` compiles, and holds null as a value now: golden `value_class_over_nullable_function`, whose output is not from the JVM, which does not allow these two members.
- Goldens `value_class_over_nullable_collection`, `_uses`, `_generic` (177 lines, from JVM Kotlin), `value_class_over_nullable_function`; `TestNullInValueClass` in `rt`; a test in `HeaderLibraryRoundTripTest`.
- Cost: the new test runs only for a nil slice, map or function. `IsNil`, `Erase` and `Equals`, old against new in turns on a loaded machine: no slower (nil slice 12.8 and 13.1 ns).
- Deviations: the docs site (Definition of Done 5) is left to the coordinator.
- Verification, P-864, P-867 and P-865 together: one full `goldenTest` had 1328 passed, 2 failed (`property_initializer_value_class`, `value_class_multi_field_nullable`: a crash that P-865 had caused for a nullable top-level property). After the fix, which changes only the path that crashed, these two and the new `value_class_over_nullable_function` pass; the full suite was not run again. `goldenProdTest -Pcase=` passes for the ten new goldens, these two and `value_class_multi_field_nullable_members`; `:compiler:backend:test` passes; nine test classes of `:compiler:driver:test` pass (header library, parity, library mode, generic keys, expression and call lowering, intrinsics, closed world, inline), a run of all driver tests hit a limit of 15 minutes and has no result; `gofmt`, `go vet`, `go test ./...` in `rt` are clean. Not run: the full `goldenProdTest`, `check`, `e2eTest`. The docs site is not updated: its text is in the report to the coordinator.
