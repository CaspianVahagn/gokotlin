# P-416 · Text of null collections inside generic values and of nil Go elements (Q1020, Q1021)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | P-405 |
| Route | major |
| Spec | rt/nulls.go (P-346, P-405 masks); docs/dialect.md (Nullable collections inside collections) |

## Goal
`"$x"` / `toString()` / `println` of a null collection inside a `T` prints `null` (not `[]`), and a nil element of a non-null `List<List<String>>` from Go prints `[]` (not `null`): text agrees with equality (silently wrong today, text only).

## Scope
- in: a `rt.ToStringNulls(v, mask)` (or the text path of the existing `Nulls` masks) used wherever the static type supplies a mask (P-346 bits; `NullsAll` for a `T` that may be a collection, as P-405); string templates, `toString()`, `println`, `joinToString` of such values, data-class `toString` of such fields.
- out: Go collections other than the P-346 shapes (Q821 stays).

## Solution (decided with the owner 2026-12-19)
Mirror P-405: equality already takes the mask; give `rt.ToString` the same mask parameter where the backend knows it, fast path when no bits are set.

## Acceptance criteria
- [x] golden `generic_null_collection_text`: the P-405 cases printed (`fun <T> show(t: T) = "$t"` with `null as List<Int>?` prints `null`), a data class `Box<T>` toString, and a Go-produced `[][]string` with a nil element printing `[]`
- [ ] rt table tests (done: `TestToStringNulls`); goktmark parity 0 differences (sentinel gate)
- [x] Q1020, Q1021 closed
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: sentinel)

## Completion note
- Date: 2026-12-20
- Summary: the text of a value now reads a nil slice or map the way its equality does (P-346, P-405). rt: `ToStringNulls(v, n)` (rt/collections.go) prints a nil slice or map at depth `d` as `null` where bit `d` of the `rt.Nulls` is set and as the empty collection (`[]`, `{}` of a map) where it is clear; `collectionString` / `elementString` are the `NullsAll` case of `collectionStringNulls` / `elementStringNulls`, so `rt.ToString` is unchanged (`ToStringNulls(v, NullsAll&^0b1)`) and `rt.ToStringNull` is `ToStringNulls(v, NullsAll)`; `Nulls.elements()` keeps the top bit, so `NullsAll` is a fixed point at any depth; `ToStringNull` unwraps an `Opt` (a `T?`) and prints a `string` / `int` without reflection (5.6 ns instead of 91-100 ns of `ToString` for a string). Backend: `TypeMapper.textNulls(type)` gives the bits of the text, unlike `nulls` with every depth below the last that the type describes set (rt's own text below an `Any` or a star projection); `IrToGo.textOf` emits `rt.ToString` for `-2`, `rt.ToStringNull` for `-1`, else `rt.ToStringNulls(v, n)` (`nullsLit`), for a template part, a `println` / `print` argument (`argFor`) and `x.toString()` (`anyCall`, the static type before the cast to `Any`) whose type is a type parameter, a collection, a nullable collection or a nullable array. So `"$t"` of a `T` that may be a collection is `rt.ToStringNull(t)` (Q1020; also the generated `toString` of a `data class Box<T>`, the inlined `joinToString` of a `List<T>`, `"" + t`), and a collection that nests a non-null collection (`List<List<String>>`, `Map<String, List<String>>`, `Array<List<String>>?`) is `rt.ToStringNulls(v, rt.NullsAll&^0b11)` (Q1021: a nil element that Go made prints `[]`). A `T` that cannot be a collection (`T : Comparable<T>`) keeps `rt.ToString`.
- Deviations from ticket/spec (+ ADR link): none. The golden's `toString()` case is `fun <T : Any> showCall(t: T) = t.toString()` (gokotlin's stdlib has no `Any?.toString()`, so `t.toString()` of an unbounded `T` does not resolve; `"" + t` covers the nullable `T`). Not covered, documented in docs/dialect.md: a Go `[][]string` with a nil element held as `Any` or inside a `T` (`Box(rows)`) prints that element as `null` (the static type is gone; the generic equality reads it the same way).
- Findings / open questions added to docs/open-questions.md: none. Q1020 and Q1021 moved to docs/close_questions.md.
- Changed goldens (33 `.go`, stdout of all 679 cases unchanged): a value of a type parameter printed by a template or `println` is `rt.ToStringNull` (generated `toString` of generic data classes and classes in generic_class_nominal_type_tests, generic_equality_null_element, generic_nullable_t, generics, generics_naming, generics_open, generics_sealed, go_iface_packages, inline_member_generic_reified_safe_cast, inline_pair_destructure, iterable_everyday_calls, library_mode_demand, library_mode_empty, local_class, mapof_inline_entries, star_projection, star_projection_cross_package, suspend_generic_type_argument, type_param_value_to_any, value_class_multi_field_nullable); a printed collection that nests a non-null collection is `rt.ToStringNulls(v, rt.NullsAll&^0b11)` (array_collection_ops, chunked_lists, collection_fusion, data_class_collections, enum_entries_print, hashed_collections_usage, list_copy_slices_clone, list_read_eval_order, mutable_list_elements, sequences_basic, sequences_lazy, set_of_lists, vararg_eval_order).
- Docs: docs/dialect.md (*Nullable collections*: "The text agrees"; the `Nulls` row of the equality table; the `a == b` of two `T` row), CHANGELOG Unreleased / Fixed. Docs site pages for the sentinel: `guide/null-safety.mdx`, `decisions/nullability.mdx`, `reference/agents.mdx`.
- Verification: new golden `generic_null_collection_text` (`.out` checked by hand against Kotlin; before the change 20 of its 40 lines differ) -> `goldenTest` and `goldenProdTest -Pcase=generic_null_collection_text` PASS; `./gradlew goldenTest -PupdateGolden` (all cases) -> 679 passed, 0 failed; `:compiler:backend:test` PASS; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` PASS (`TestToStringNulls`, `TestNullsAllocs` text forms: no allocation beyond `ToString` / `ToStringNull`); `go test -bench BenchmarkToStringNulls` in rt: `[][]string` of 4 rows 1.10-1.26 us `ToString`, 1.14-1.38 us `ToStringNulls` (loaded machine); `./gradlew launcherSync`: `gokt/` unchanged. goktmark parity: left to the sentinel's gate.
