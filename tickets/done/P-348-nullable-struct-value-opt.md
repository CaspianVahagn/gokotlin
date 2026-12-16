# P-348 · A nullable struct value class is `rt.Opt[T]`, not a box (ADR-0055 phase 2)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, P-332 follow-up) |
| Depends on | P-347 |
| Route | major (backend: types and nullability) |
| Spec | ADR-0055 §1 (phase 2), ADR-0021 (`rt.Opt[T]` and its boundary conversions), D12, docs/dialect.md "Generics" (`T?` as `rt.Opt[T]`) |
| Release | 0.10.x, with or right after P-347 (changes only signatures written against P-347) |

## Goal
`fun find(...): Segment?` and `lastOpenedBlock(): Block?` return `rt.Opt[Segment]` / `rt.Opt[Block]` values: no allocation for a non-null result
(measured 1 alloc / 32 B with the box, 0 with the flag).

## Scope
- in:
  - For a value class with several properties (the struct form of P-347), `X?` as a whole type of a local, parameter, result or property is `rt.Opt[X]`: `null` -> `rt.None[X]()`, a value -> `rt.Some(v)`, `x == null` / `!= null`, `x!!` (`Get()`), smart casts (`Value()`), `?.`, `?:`, `as? X`, `x?.let { }`, `if (x == null) return`, `when` with `null` branch.
  - Boundaries, as ADR-0021 does for generic `T?`: inside another type (`List<X?>`, `Map<K, X?>`, `Pair<X?, Int>`, a type argument, a function type) it stays `*X`; conversions `rt.OptBox(p)` / `o.Ptr()`; into `Any?` / an interface `o.Any()` / the value; from a Go function or a generic `T?`.
  - A property whose type contains its own class (`val next: Node?` in `value class Node`) keeps the box (a Go struct cannot contain itself).
  - The one-property value classes keep `*X` (Q812 decides whether they follow in 0.11.0).
- out: the niche form (zero value = null, Q812); nullable `Pair` results (P-349).

## Acceptance criteria
- [x] golden `value_class_multi_field_nullable` (every operation above, each boundary in both directions, `List<Segment?>`, a generic `fun <T> f(t: T?)` called with a `Segment?`, `Any?`, recursive `Node?` field) with a `.escape` file: no `rt.Ptr` / `&Segment` escape for `find()`-style results.
- [x] `TestAllocs`-style pin (golden or rt test): a non-inlined `Segment?` result with a hit is 0 allocs/op.
- [x] `docs/dialect.md` (value classes; D12 note), ADR-0055 linked (docs site: sentinel).
- [ ] goktmark (sentinel): `Block` as a value class, `lastOpenedBlock(): Block?`; allocs/op of `_data.md` / README `-gfm` measured (estimate ~13.1k / ~6.7k with P-347).
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Reuse: `rt/opt.go` (`Some`, `None`, `OptBox`, `Ptr`, `Get`, `Value`, `Any`), the generic-`T?` lowering of ADR-0021 (find where it keys on "a type parameter" and widen it to "a struct value class"). Evidence: `docs/research/2026-12-p332-struct-values/after/opt_test.go`.

## Completion note
- Date: 2026-12-16
- Summary: For a value class with several properties, `X?` as the whole type of a local, parameter, result or property is `rt.Opt[X]`. Design ("box canonical"): `TypeMapper.map(Segment?)` stays `*Segment` everywhere (so substituted generic types, collections, function types and every existing box path are unchanged); declarations accepted by `TypeMapper.optParam` / `optReturn` / `optField` / `optVariable` get the Go type `rt.Opt[Segment]` (`FileGen.declType`, used by signatures, struct fields, value-class fields, accessors, captures of anonymous objects, overridden / erased interface signatures, locals, try result variables); a write into one goes through `FileGen.exprInto` / `intoOpt` (`rt.Some(v)`, `rt.None[X]()`, `rt.OptBox(p)`, `rt.AsOpt` / `rt.AsOptCast`, a read of another Opt as itself); a read of one is first the box `o.Ptr()`, remembered by identity, and the new Go-AST pass `codegen/OptReads.kt` (run per file before imports are computed) rewrites the uses that need no box: `== nil` -> `IsNull()`, smart cast / member -> `Value()`, `rt.Deref` -> `Get()`, `rt.EqVal` / `rt.EqPtr` -> Go `==`, `rt.EqValEquals` / `rt.EqPtrEquals` -> new `rt.EqOptValEquals` / `rt.EqOptEquals`, `rt.Str` / `rt.ToString(rt.IfaceOrNil(..))` -> `rt.ToString(o)`, `rt.AnyOrNil` -> `o.Any()`, `rt.BoxValue[I]` -> new `rt.OptValue[I]`, `rt.OptBox(o.Ptr())` -> `o`. Keep the box (Go form fixed elsewhere): an override whose overridden member has no Opt there (`Source<T>.get()`), `fun interface` members, lambdas and local functions, enum constructors and fields, `vararg`, a property of the class's own type (`holdsByValue`) and the primary-constructor parameter that initialises such a box property, single-property value classes (Q812), for-loop variables, lowering temporaries initialised from a box read. A function / bound / unbound member reference to a function with an Opt in its signature is an adapter func literal (`optAdapter`). A temporary of a generic `T?` result with `T = Segment` is the Opt.
- Deviations: a second golden `value_class_multi_field_nullable_members` (open class + override, interface property / default method, generic classes, anonymous-object capture, object / companion, extension property, secondary constructor, defaults, destructuring, `@Throws`, bound and unbound references, operator `get`, local function, own-type property) to keep the main golden readable. `value_class_multi_field` and `value_class_multi_field_uses` goldens updated (`Find` returns `rt.Opt[Segment]`; `value_class_multi_field.escape`: the `find` line is now a `!...moved to heap` line, the `Chain` argument boxes stay). rt additions: `OptValue`, `EqOptEquals`, `EqOptValEquals` (with table tests). ADR-0055 gets a "Phase 2 implemented" paragraph (no decision change).
- Findings: Q828 (`is Segment` on a `Segment?` subject reported, pre-existing), Q829 (boxes from non-inline generic / stdlib `T?`, performance).
- Verification: `goldenTest -Pcase=` `value_class_multi_field_nullable` (with `.escape`), `value_class_multi_field_nullable_members`, `value_class_multi_field` (with `.escape`), `value_class_multi_field_uses`, `value_class`, `value_class_over_interface`, `nullable_value_class_into_iface` PASS; the `.out` of both new goldens checked line by line against Kotlin semantics; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` PASS incl. `TestFindOptAllocs` (non-inlined `findOpt` hit 0 allocs/op, miss 0, the phase-1 box 1); `:compiler:backend:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, `:compiler:driver:test --tests LineCoverageTest` (both new goldens added) `--tests NestedClassesLeakTest`, `:compiler:driver:leakTest` PASS; full `goldenTest` 579 passed, 0 failed. Docs site pages and the goktmark measurement left to the sentinel.

