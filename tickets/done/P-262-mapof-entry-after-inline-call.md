# P-262 · `mapOf` rejects an `a to b` entry after an earlier entry when a later entry is an inline call with a local (GK-101)

| Field | Value |
|---|---|
| Stage / WP | genki findings v0.6.2 / v0.7.0 (2026-12-12) |
| Depends on | — |
| Route | major |
| Spec | `compiler/backend/.../IrToGo.kt` (map literal intrinsic, ~line 3538); hoisting of inlined blocks (temporaries `_t<n>`); genki `docs/gokotlin-findings.md` GK-101 |

> Verified 2026-12-13: reproduced on v0.7.0-alpha in a scratch project; reproduced with a plain inline function with a local, no http DSL needed.

## Goal
`mapOf("a" to "x", "env" to r.query("env"))` compiles in any entry order when every entry is an `a to b` literal in the source.

## Scope
- in: the map literal intrinsic (`mapOf`, `mutableMapOf`, `hashMapOf`, `linkedMapOf` and whatever else shares the path) when hoisting of a later entry's inlined body (an inline function with a local `val`) moves earlier entries into temporaries: the hoisted temporary of a `to` pair is still read as an entry (key and value hoisted separately, or the `Pair` temporary recognised as coming from a `to` call), evaluation order kept as in Kotlin.
- out: a real `Pair` value (a variable, a function result) as a map literal element: keeps the diagnostic.

## Acceptance criteria
- [x] golden `mapof_inline_entries`: the three GK-101 functions (`map2`, `map2b`, `map1`), an inline function with a local in the first, middle and last entry, and an entry with a side effect before it (order visible in `.out`); readable Go (no `Pair` struct built and then unpacked)
- [x] a negative golden: a `Pair` variable as element keeps `unsupported: @GoIntrinsic of mapOf: a Pair value ...`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Probable cause (finding text): the inliner hoists the earlier entries into temporaries to keep the evaluation order, and the intrinsic then sees a `Pair` variable instead of a `to` call. A top-level inline function without a local in the same position compiles. Repro uses `gokotlin.http` `Request.query`; a plain inline function with a local should reproduce it without the http DSL.

## Completion note (2026-12-13)
- **Cause:** not the inliner. `ExpressionToStatementLowering.value` hoists the operands of a `vararg` left to right; when a later element needs statements (the block of an inline function with a local), every earlier element that is not pure is spilled into a temporary. An `a to b` element is a call, so it was spilled whole, `val _t1: Pair = "a" to "x"`, and the map literal intrinsic (`IrToGo.varargHole`) then saw a `Pair` variable and reported `a Pair value as an element of a map literal`. A first entry never had an earlier element to spill, which is why `map2b` / `map1` compiled.
- **Fix (layer: the expression lowering, where the spill is decided):** in the `IrVararg` case of `value`, an element that is Kotlin's `a to b` (`kotlin.to`, both arguments present; `isKotlinTo`) contributes its key and its value as two operands instead of one; `operands` spills them like any other operand (constants and reads of `val`s / unassigned `var`s not at all) and the results are written back into the `to` call, which stays in place. Making the Pair runs nothing, so evaluation order is Kotlin's: left to right, key before value. A user-defined `to` (which may run anything) is not flattened. The intrinsic in `IrToGo` is unchanged and still sees `a to b` calls; no `Pair` is built and unpacked (`map[string]string{_t1: _t2, _t3: t + "!", "k3": Log("v3")}`).
- **Siblings:** the stdlib has `mapOf` and `mutableMapOf` only (no `hashMapOf` / `linkedMapOf`); both, and the `rt.HashMap` and key-struct forms, go through the same `varargHole`. The fix is in the vararg lowering, so it covers them all (golden: `mutable`, `keyed`). Other varargs with `to` elements (`listOf("a" to log("x"), "b" to q(r))`) now spill the key / value instead of the Pair too: same order, one temporary fewer. Other readers of `to` literals (`multiReturn`, `isTupleMaker`, `isKotlinTupleMaker`) read a `return` value or a call argument, not a vararg element; the existing tuple goldens are unchanged.
- **Golden `mapof_inline_entries`:** the three GK-101 functions with the real `gokotlin.http` `Request.query` (an inline extension with `val q = url.query()`) on an `httptest.newRequest`, an inline call with a local in the first, middle and last entry and as a key, entries with side effects before the inline call (`.out` shows `eval k1`, `eval v1`, `eval k2`, `eval v3` in Kotlin's order), `mutableMapOf`, a `var` that a later entry's inlined lambda assigns (spilled, `before = 0`), and a data class key (`_t1 := NewKey(1)`, `_t2 := NewKey(2)` before the inline body). `.out` written by hand from Kotlin semantics; the run output is identical.
- **Negative golden `mapof_pair_value_unsupported`:** a `Pair` variable, a function result, and a `Pair` variable next to an inline entry keep `unsupported: @GoIntrinsic of mapOf: a Pair value as an element of a map literal ...` (`.err`).
- Deviations: none. No ADR (no rule changed; a lowering detail).
- Docs: `docs/dialect.md` (the `mapOf` row of the collections table). Docs site (`../gokotlinDocs`, not edited here): `guide/data-classes.mdx` (the `a to b` inside `mapOf(...)` sentence), then `pnpm run publish`.
- Findings added: Q672 (silently wrong: a closure-assigned `var` read in a `vararg` element before an element that calls the closure, `listOf(n, inc())` prints `[1, 1]`; pre-existing, not on the `to` path), Q673 (a loop variable passed to an inlined stdlib function with a `= this` default loses its name).
- Verification (2026-12-13, targeted, the sentinel runs the full gate):
  - `./gradlew goldenTest -Pcase=mapof_inline_entries` PASS (gofmt / vet clean, stdout matches)
  - `./gradlew goldenTest -Pcase=mapof_pair_value_unsupported` PASS (diag)
  - one by one, unchanged: `mixed_map_literal`, `collections_map_set`, `collection_literal_at_expected_type`, `everyday_calls`, `else_if_hoisted_condition`, `expression_body_unit_inline`, `generic_map_lookup_elvis`, `data_class_collections`, `inline`, `inline_discard`, `destructuring`, `list_plus_list`, `pairs`, `pair_transforms`, `collections_iter`, `collection_transforms`, `http_dsl_server`, `sequences_basic` PASS
