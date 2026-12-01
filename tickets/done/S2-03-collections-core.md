# S2-03 · Collections core (List/Map/Set) + ADR on `MutableList` representation

| Field | Value |
|---|---|
| Stage / WP | S2.3 (plan) |
| Depends on | S2-01, S1-04 |
| Route | scout |
| Spec | docs/spec/03-core-language.md#collections-d13d15 |

## Goal
Implement core collection types and operations with D13-D15 representations, and decide in an ADR whether `MutableList<T>` is `[]T` or `*[]T` (open question Q4).

## Scope
- in: `List`, `MutableList`, `Map`, `MutableMap`, `Set`, `MutableSet`, `Array`/`IntArray` basics
- in: `listOf`, `mutableListOf`, `emptyList`, `mapOf`, `mutableMapOf`, `setOf`, `mutableSetOf`, `buildList`, `buildMap`
- in: `size`, `isEmpty`, `get`/`[]`, `set`/`[]=`, `add`, `addAll`, `removeAt`, `remove`, `contains`/`in`, `indices`, `lastIndex`, iteration, map `getOrDefault`/`getOrPut`/`containsKey`
- in (moved from S1-04): `for (x in xs)` over List/Array/String → `for _, x := range xs`, `for ((i, x) in xs.withIndex())` → `for i, x := range xs`, `for (i in xs.indices)`, `for ((k, v) in map)` → `for k, v := range m`; `ForLoopsLowering` (S1-04) reports every `for` it does not recognise as unsupported, extend it there; map iteration order is unspecified (D14); `String` iteration must decide UTF-16 chars vs Go runes; also `x in collection` / `!in` branches of `when` (S1-03)
- in: ADR `docs/adr/0004-mutablelist-representation.md` deciding `[]T` vs `*[]T`, with consequences for aliasing, function params, fields, and Go interop (S5-04 stubs map `[]T` to `MutableList<T>`)
- in: append a follow-up row to `docs/open-questions.md` referencing the ADR (do not edit the Q4 row)
- in (decided while implementing): `a to b` as an element of `mapOf` / `mutableMapOf` is read as the entry `a: b` (no Pair at run time); `Pair` values, `Map.Entry` objects and `m[k]` (`V?`) stay out (S2-08, S3-09)
- out: `removeAt` / `remove` / `add` / `put` as a *value* (Q63); transforms → S2-04; aggregates → S2-05; list/set/map equality semantics (slices are not comparable) → S3-12; `Sequence` out of POC (T17); `LinkedMap` ordered map post-POC; sorting → S2-04/S2-05 where listed

## Deliverables
- `docs/adr/0004-mutablelist-representation.md` (new) – decision, alternatives, consequences (use ADR template from S0-08)
- `stdlib/src/kotlin/collections/Collections.kt` (new) – interfaces + `inline` helpers
- `stdlib/src/kotlin/collections/MutableCollections.kt` (new)
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/CollectionCodegen.kt` (new) – `[]T`, `map[K]V`, `map[T]struct{}` type mapping, `append`/`delete` forms
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/MutableListLowering.kt` (new) – the ADR's chosen scheme (addressability/`*[]T` handling)
- `tests/golden/collections_core.kt` + `.out` + `.go` (new)
- `tests/golden/collections_alias.kt` + `.out` (new) – `add` through a function param and a field is visible to the caller
- `tests/golden/collections_map_set.kt` + `.out` (new)

## Acceptance criteria
- [x] ADR committed, status Accepted, cited from `docs/dialect.md`; Q4 follow-up row appended
- [x] `val xs = mutableListOf(1,2); xs.add(3)` → `xs := []int{1, 2}; xs = append(xs, 3)`
- [x] `fun fill(l: MutableList<Int>) { l.add(1) }` caller sees the added element (`collections_alias.out`)
- [x] `mapOf("a" to 1)` → `map[string]int{"a": 1}`; `setOf(1)` → `map[int]struct{}{1: {}}`
- [x] `xs[i]` → `xs[i]`; `xs.size` → `len(xs)`; `x in xs` → inline loop or `slices.Contains` (decide in ADR), no helper left
- [x] `buildList { add(1) }` has no builder object in output
- [x] Generated `.go` contains no call to the inlined stdlib function(s) and no closure for inlined lambdas
- [x] `./gradlew goldenTest` green incl. new cases
- [x] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: nothing in backend.common for collections; rely on S2-01 inlining; check `PropertiesLowering` for `size`/`lastIndex`
- ADR must weigh: `[]T` fast and idiomatic but `add` inside a callee loses the append; `*[]T` correct aliasing but pointer noise at Go boundary; hybrid (spec: pointer when passed to non-inline funcs or stored) and cost on S5 interop
- pitfall: Go map iteration order not insertion order (D14), randomised; tests must sort or use single-entry maps
- pitfall: Go unused variable when `val` list only used via `in`
- pitfall: Go has no generic methods; collection member functions compile as generic top-level funcs or inline loops
- pitfall: reading from a nil map is fine, writing panics; `mutableMapOf()` must `make`
- pitfall: `List.equals` cannot use `==`; see S3-12
- dialect.md: collection representation, aliasing rules, map order

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: [ADR-0004](../../docs/adr/0004-mutablelist-representation.md) (Accepted): a `MutableList<E>` is `*[]E`; a local list that nobody else can reach is the bare slice `[]E` (`codegen/MutableLists` analysis on the final IR: fresh initializers and borrow-only uses). `List`/`Collection`/`Iterable` are `[]E`, `Map`/`MutableMap` `map[K]V`, `Set`/`MutableSet` `map[E]struct{}` (`TypeMapper`; keys limited to integers, `Char`, `Boolean`, `String`, Q11). Stdlib `kotlin/collections/{Collections,MutableCollections,CollectionFactories}.kt`: interface members and factories are `@GoIntrinsic` templates (`len`, `append`, `slices.Delete/Contains/Index`, `delete`, `clear`, `rt.HasKey` / `rt.GetOrDefault` for map presence); `buildList`, `buildMap`, `MutableList.remove`, `MutableMap.getOrPut` are inline Kotlin over them (type parameters `reified` so the inliner keeps the local types, Q66). `ForLoopsLowering` compiles `for` over list/set/map/array/string, `withIndex()`, `indices`, `keys`, `values` into Go `range` / counting loops (`GoktOrigins.RANGE_VALUE/KEY/PAIR`); `x in xs` / `!in` and `in` branches of `when` are `slices.Contains` / `rt.HasKey`. `IntArray(n)` and the other primitive array constructors are `make([]T, n)`. `rt/maps.go` (+ test) adds `HasKey`, `GetOrDefault`. Two small fixes in shared lowerings: `ReturnableBlocks` strips an upcast `IMPLICIT_CAST` (`MutableList<Int>` to `List<Int>`), `ExpressionToStatementLowering` drops an effect-free comparison left as a statement (`list.remove(x)` whose result is discarded).
- Deviations from ticket/spec (+ ADR): ADR-0004 refines plan D13 (`MutableList` is `*[]T`, bare `[]T` when private); no `CollectionCodegen.kt` / `MutableListLowering.kt` (type mapping is `TypeMapper`, the box/no-box decision `codegen/MutableLists.kt` + `IrToGo.listValue/exprAs`, the loops `ForLoopsLowering`); `mapOf("a" to 1)` is supported through the minimal path (the vararg elements `a to b` of a map factory are the entries, Pair values are S2-08); `m[k]` is reported (needs `V?`, S3-09) and `getOrDefault` / `getValue` are the reads; value uses of `add`/`remove`/`removeAt`/`put` are reported (Q63); goldens: `collections_core`, `collections_alias`, `collections_map_set`, `collections_iter`, `collections_unsupported` (negative); the spec ASSUMED `*[]T` bullet was rewritten to the ADR; Q15 (collection equality) stays with S3-12, nothing emitted; `Array` API is only constructors, `iterator`, `indices`, `withIndex` (Q69, Q53 stays the owner).
- Findings / open questions added to docs/open-questions.md: Q64 (Q4 follow-up: ADR consequences, `List` view is a snapshot, S5-04 stub mapping), Q65 (`m[k]`, Entry, Pair), Q66 (reified stdlib locals, inline result temporaries), Q67 (`rt` helpers for map presence), Q68 (string iteration unit), Q69 (array API), plus Q63 / Q70 from S2-06
- Verification: `./gradlew build` and `./gradlew check` pass (44 PASS, int64_semantics SKIP; no existing golden changed; all new `.go` are gofmt and vet clean via the runner); `LineCoverageTest` extended with the new cases; `IntrinsicTest`; `(cd rt && go vet ./... && go test ./...)`; `spec-lint docs/spec` 0 errors.
