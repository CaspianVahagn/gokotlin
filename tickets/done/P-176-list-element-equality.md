# P-176 · List lookups use data-class equality like `==` (GK-043)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-043"; ADR-0019 (collections), `docs/dialect.md` equality section |

## Goal
`contains`, `in`, `indexOf`, `lastIndexOf`, `remove(element)` and `containsAll` on lists use the same equality as `==`, also for interface element types.

## Scope
- in: route element-equality list operations through the `rt` equality helper that `==`/`distinct`/sets use; `slices.Contains`/`Index` only for primitive, string and other comparable non-class element types
- in: interface element types (sealed interfaces): a helper that calls `Equals` when the dynamic type has it, `==` otherwise; no more `S does not satisfy ~[]E` Go errors
- in: check `MutableList`, `ArrayList`, `Array` and `Sequence`/`Iterable` variants of the same operations

## Acceptance criteria
- [x] golden per operation with a data class element and a sealed-interface element type; `.out` matches Kotlin/JVM semantics
- [x] no `go build` failure for `List<Interface>.contains`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-043. Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `@GoIntrinsic` has a new alternative template `equalsTarget` (stdlib `Intrinsics.kt`, `Builtins.intrinsic`, `IntrinsicSpec.forEquals`), chosen in `IrToGo.expandIntrinsic` when the element type of the receiver list / array is not one whose Go `==` is Kotlin's `equals` (`goEqualElement`: non-null `Int` / `Long` / `Short` / `Byte` / `Char` / `Boolean` / `String` / unsigned, enums, a final class without `equals`, a Go struct class pointer). `Collection.contains` (`in`, `!in`), `List.indexOf`, the new `List.lastIndexOf`, `Array<T>.contains` and the new `Array<T>.indexOf` / `lastIndexOf` use it: `slices.Contains` / `slices.Index` / `rt.LastIndex` stay for those element types; every other element (data class, class with `equals`, open class, interface incl. sealed, `Any`, type parameter, nullable element, `Double` / `Float`, list, value class) is `rt.ListContains` / `rt.ListIndexOf` / `rt.ListLastIndexOf` (new in `rt/collections.go`): `rt.Equals(x, e)` with the argument as the receiver of `equals` as on the JVM, the argument passed as `any` so a `*Log` searched in a `[]Message` compiles (the GK-043 `S does not satisfy ~[]E` error). `remove(element)`, `-=`, `xs - x` and `xs - ys` follow through `indexOf` / `contains`. New `List<T>.containsAll(List<T>)` / `containsAll(Set<T>)` (inline loops over `contains`). The P-140 rule that made a type parameter `comparable` for `contains` / `indexOf` in `TypeMapper.keyUses` is removed (no longer needed; a data class may now instantiate such a declaration).
- Goldens: `list_contains_equality`, `list_index_of_equality`, `list_last_index_of_equality`, `list_remove_equality`, `list_contains_all_equality` (data class and sealed-interface elements in each, plus nullable, generic, Array, MutableList shared through a class, open class with an `equals` subclass, `Double` NaN / -0.0, list elements, and the `slices.*` fast path); `generic_class_key_comparable` regenerated (`Bag[T any]`, `rt.ListContains`, `rt.ListIndexOf`). rt table test `TestListEquality`.
- Deviations from ticket/spec (+ ADR link): `Sequence.contains` already used `==` (inline loop with `rt.Equals`), so no change. `Iterable<T>.contains` does not exist in the stdlib and was not added; `containsAll` only for a List receiver (Q519). No ADR: the representation does not change, only the operation chosen.
- Findings / open questions added to docs/open-questions.md: Q519 (containsAll forms), Q520 (value-class elements compare like `==` of value classes).
- Verification: `./gradlew goldenTest -Pcase=<5 new cases>` PASS; `./gradlew build` (unit tests, 401 goldens, launcherCheck) green; `./gradlew e2eTest` green; `(cd rt && go vet ./... && go test ./...)` green.
