# P-811 · A data class with a `Comparable<Int>` property is refused

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-806 |
| Route | major |
| Spec | docs/dialect.md (data classes) |

## Goal
`data class Cmp(val c: Comparable<Int>)` compiles; `println(Cmp(5))` prints `Cmp(c=5)` as on the JVM.

## Scope
- in: `hashCode`, `equals` and `toString` over a property of type `Comparable<T>`; also nullable, in a value class, and with `T` a type parameter
- in: the message is at `1:1`, the class, and names no way out: ``unsupported: `Comparable.hashCode()` has no Go mapping``. Any case that stays refused is reported at the property
- note: `hashCode()` of a `Comparable<Int>?` variable works already

## Acceptance criteria
- [x] Same output as the JVM, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-806 (2026-12-29).

## Completion note

- Date: 2026-12-30
- Cause: a call `c.hashCode()` of a `Comparable<T>` goes to the member that `Comparable` inherits from `Any`, and only `Any`'s own members were known. A `Comparable<T>` is Go's `any`, so it is the same call (`rt.HashCode`, `rt.Equals`, `rt.ToString`; `StdlibMembers.isAnyMemberOfComparable`).
- With a type parameter as `T` (`data class G<T>(val c: Comparable<T>)`) the generated `copy` was then `NewG(c)`, from which Go cannot infer `T`: it is written now, `NewG[T](c)` (`Generics.mentionsInGo`). Older, same cause: `fun <T> f(c: Comparable<T>)` called with a `Comparable<Int>` was an internal error (`cannot infer T`).
- The null test of a nullable `Comparable` in a generated `hashCode` is gone, `rt.HashCode` gives 0 for null (`NullableHash`).
- An error about a call in a generated `equals`, `hashCode` or `toString` is reported at the property that the call reads (`IrToGo.generatedFrom`), for every type.
- Forms compared with the JVM: 17 property types (seven `Comparable<..>`, also `Number`, `Any`, collections, a pair, an entry), each in a data class, nullable, in a value class and in a nullable value class; type parameter, override of an interface property, `var`, a class with its own `equals` as the value, references (`c::hashCode`), a library read from its header.
- Still a diagnostic: `c.compareTo(3)` and `c < 3` of a `Comparable<Int>` (not part of the ticket, reported as a finding), `CharSequence` as a type.
- Golden `data_class_comparable`; driver test in `HeaderLibraryRoundTripTest`.
- Deviations: none.
- Verification: the three tickets together, after the last change of the compiler: full `goldenTest` 1298 passed, 0 failed, no existing golden changed; `:compiler:backend:test` 60, `:compiler:driver:test` 360 (2 skipped), 0 failed. `compareJvm -Pseed=2`: 977 of 986 the same, 3 refused as documented, 0 refused without need, 6 different; the task reports the six as new, because `known.txt` has seed 1 only, and all six differ in the same way with the unchanged compiler. The new goldens have the output of JVM Kotlin 2.5.0, also with `--prod`. Not run: full `goldenProdTest`, `e2eTest`, `launcherCheck`, the sample projects.
