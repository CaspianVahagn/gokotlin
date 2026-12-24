# P-468 · `compareBy` / `thenBy` compare typed keys

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (comparators) |

## Goal
A key selector with a known non-null type is compared without boxing it into `any`.

## Evidence (0.18.0-alpha)
`compareByDescending<ScanNode> { it.bytes }.thenBy { it.name }` (eva `Tree.kt`) calls `rt.CompareValues(b.Bytes, a.Bytes)`, which boxes both keys at every comparison. Sort of 200 items by two keys: 115 µs and 3972 allocations, typed 24 µs and 1. [smell analysis](../../docs/research/2026-12-generated-go-smells/README.md) A1, details in `eva.md`.

## Scope
- in: `compareBy`, `compareByDescending`, `thenBy`, `thenByDescending`, `compareValues`, and `sortedBy` / `sortBy` / `maxBy`-like functions if they box too: `cmp.Compare` for non-null integers and `Char`, the order of Go strings for `String`, Kotlin's order for `Float` / `Double` (NaN greatest, -0.0 < 0.0), chosen by the static type after inlining
- out: folding a comparator chain into one function literal (A1 (b) in the report) unless it falls out for free

## Acceptance criteria
- [x] golden: Int, Long, String, Char, Double with NaN and -0.0, a nullable key, a user `Comparable`, a type parameter key, a stored comparator; the last three keep `rt.CompareValues`
- [x] the value of `comparator.compare(a, b)` is the same as before for every type
- [x] an allocation test or benchmark shows 0 allocations per comparison for Int and String keys
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
`rt/compare.go`, `stdlib/src/kotlin/Comparator.kt`. The declared type of the selector is `Comparable<*>?`, so the static type is that of the inlined lambda's result.

## Completion note

**2026-12-24.** `compareValues` is chosen by the static type of both operands in `IrToGo.typedCompare` (not by overloads): non-null `Byte` / `Short` / `Int` / `Long` / unsigned / `Char` / `String` are `cmp.Compare`, `Double` / `Float` are `rt.CompareDoubles` (new, `rt/compare.go`), the implicit upcast of the inliner is looked through, everything else (also `Boolean`, enums, value classes, two constants) stays `rt.CompareValues`. -1 / 0 / 1 as before. `sortedBy`, `sortBy`, `maxBy` and friends were already typed, nothing changed there. Stdlib unchanged.

Found and fixed on the way (both threw `ClassCastException` at run time): a nullable primitive / `String` key reached the helper as its box (now `rt.AnyOrNil` / `rt.IfaceOrNil`); and a class with `compareTo` is no `Comparer[any]`. No reflection (review): `IrToGo.typedCompareTo` calls the method at the call site, `a.CompareTo(b)` for non-null keys (value classes too), `rt.CompareRefs(a, b)` for nullable class keys (both as the base class when `compareTo` is inherited from it), `rt.CompareBoxed` for a nullable value class. The result is the `compareTo` value, as in Kotlin.

Stays as in 0.18.0-alpha (`rt.CompareValues`, `ClassCastException` for a class): a type parameter, `Comparable<*>`, a generic class, a key typed as an interface or abstract class that only inherits `Comparable`'s `compareTo` (its Go type has no method), and a nullable key of an interface type. A selector lambda over a type parameter (`compareBy { it.first }`) was and is a compile error (Q1141).

Measured (`go test -bench`, generated code of 0.18.0-alpha against this tree): sort of 200 by `Long` descending then `String` 91.2 µs, 3981 allocations -> 18.9 µs, 1; one `Int` comparison 9.8 ns -> 2.4 ns (0 -> 0 allocations); one `String` comparison 58 ns, 2 allocations -> 6.1 ns, 0.

Verification: goldens `comparator_typed_keys` (class, nullable class, subclass, value class and nullable value class keys) and `list_plus_vararg`; `rt` table test `TestCompareTypedKeys`; `goldenTest` 749 passed, `:compiler:backend:test` ok, `rt` gofmt, vet and tests ok.

