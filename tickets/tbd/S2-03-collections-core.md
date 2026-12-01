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
- out: transforms → S2-04; aggregates → S2-05; list/set/map equality semantics (slices are not comparable) → S3-12; `Sequence` out of POC (T17); `LinkedMap` ordered map post-POC; sorting → S2-04/S2-05 where listed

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
- [ ] ADR committed, status Accepted, cited from `docs/dialect.md`; Q4 follow-up row appended
- [ ] `val xs = mutableListOf(1,2); xs.add(3)` → `xs := []int{1, 2}; xs = append(xs, 3)`
- [ ] `fun fill(l: MutableList<Int>) { l.add(1) }` caller sees the added element (`collections_alias.out`)
- [ ] `mapOf("a" to 1)` → `map[string]int{"a": 1}`; `setOf(1)` → `map[int]struct{}{1: {}}`
- [ ] `xs[i]` → `xs[i]`; `xs.size` → `len(xs)`; `x in xs` → inline loop or `slices.Contains` (decide in ADR), no helper left
- [ ] `buildList { add(1) }` has no builder object in output
- [ ] Generated `.go` contains no call to the inlined stdlib function(s) and no closure for inlined lambdas
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
