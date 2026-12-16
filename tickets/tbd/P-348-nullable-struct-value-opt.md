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
- [ ] golden `value_class_multi_field_nullable` (every operation above, each boundary in both directions, `List<Segment?>`, a generic `fun <T> f(t: T?)` called with a `Segment?`, `Any?`, recursive `Node?` field) with a `.escape` file: no `rt.Ptr` / `&Segment` escape for `find()`-style results.
- [ ] `TestAllocs`-style pin (golden or rt test): a non-inlined `Segment?` result with a hit is 0 allocs/op.
- [ ] `docs/dialect.md` (value classes; D12 note), docs site, ADR-0055 linked.
- [ ] goktmark (sentinel): `Block` as a value class, `lastOpenedBlock(): Block?`; allocs/op of `_data.md` / README `-gfm` measured (estimate ~13.1k / ~6.7k with P-347).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Reuse: `rt/opt.go` (`Some`, `None`, `OptBox`, `Ptr`, `Get`, `Value`, `Any`), the generic-`T?` lowering of ADR-0021 (find where it keys on "a type parameter" and widen it to "a struct value class"). Evidence: `docs/research/2026-12-p332-struct-values/after/opt_test.go`.
