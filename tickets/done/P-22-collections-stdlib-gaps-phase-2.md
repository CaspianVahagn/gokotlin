# P-22 · Collections and stdlib gaps, phase 2 (from P-10)

| Field | Value |
|---|---|
| Stage / WP | S2 (plan), post-POC; split from P-10 on 2026-12-02 |
| Depends on | R-01, P-10 |
| Route | scout |
| Spec | docs/open-questions.md Q197 Q198 Q199 Q200; docs/adr/0004 (collections) |

## Goal
Nullable collection types and the rest of the array API compile; the remaining P-10 findings are decided.

## Scope
- in: Q199 nullable collections (`List<Int>?` as a variable / parameter / return type), `Array<T>.copyOf(newSize)`, `sort`, `sum`, `toTypedArray`, `copyInto`, `asList` of non-byte arrays
- in: Q197 decide the text order of sets / maps (insertion order as Kotlin's `LinkedHashMap`, or keep key order and document); Q198 snapshot semantics of a `MutableList` stored in a `List` element (document or change); Q200 hide `getOrZero` from the public `kotlin.collections` API
- out: Q11 Q67 Q73 (P-18)

## Acceptance criteria
- [x] golden cases: `nullable_collections`, `array_api_2`; `collections_unsupported` updated
- [x] Q197 Q198 Q199 Q200 dispositioned; `docs/dialect.md`; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: **Nullable collections** (Q199, [ADR-0019](../../docs/adr/0019-nullable-collections.md)): `List<T>?` / `Set<T>?` / `Map<K, V>?` / `MutableList<T>?` have the Go type of the collection and `nil` is `null` (`TypeMapper.isNullableCollection`, `isNilable`); `== null`, `!!`, `println` / templates / `toString` / `==` / `hashCode` of one (`rt.ToStringNull`, `EqualsNull`, `HashCodeNull`), `MutableList<T>?` as `List<T>?` (`rt.ListOrNil`); the invariant that no program-made collection is nil (`sorted()` is now `rt.SortedOrdered`). **Array API**: `Array<T>.copyOf(n)` (`Array<T?>`), `sort` / `sorted`, `sum`, `toTypedArray` / `toIntArray` ..., `copyInto` (`rt.CopyInto`), `asList` of every array. **Q197 (owner decision: plain Go maps)** documented exactly in `docs/dialect.md`; added `Map.keys` / `Map.values` (copies), `Set.sorted()` / `keys.sorted()` (`rt.Keys`, `rt.Values`, `rt.SortedKeys`) as the stable-order tool. **Q198** documented (snapshot). **Q200** `getOrZero` moved to `gokotlin.internal` (`stdlib/src/gokotlin/InternalHelpers.kt`, with the new `arrayCopyInto`), hidden from users.
- Deviations from ticket/spec (+ ADR link): ADR-0019 is new (nullable representation). Added beyond the ticket text: `Map.keys` / `Map.values` / `Set.sorted()` (needed for the Q197 recommendation; `keys` / `values` were bodyless and unusable outside a `for` loop). `toSortedMap()` not added (a sorted map is not a Go map; `keys.sorted()` is the replacement). Changed existing golden `.go`: `collection_transforms` (`slices.Sorted(slices.Values(xs))` is `rt.SortedOrdered(xs)`: the former returns nil for no elements, which would be `null`); `collections_unsupported` (`.kt` / `.err`: the `List<Int>?` lines are no longer an error; a nullable `Map<Double, Int>?` pins the key check instead).
- Findings / open questions added to docs/open-questions.md: Q205 (String `<` / `compareTo`, Int `compareTo` call unsupported), Q206 (`List<Double>.sorted()` NaN order), Q207 (still missing: `Set.toList()`, `entries`, `Map.forEach`, `sortedDescending`, array `reverse` ...). Q197-Q200 resolved.
- Verification: `(cd rt && go vet ./... && go test ./...)` pass; `./gradlew check :cli:test e2eTest --rerun-tasks --no-build-cache` BUILD SUCCESSFUL (golden 184 passed, e2e 5 passed).
