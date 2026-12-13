# P-274 · **Silently wrong:** a `vararg` element that reads a `var` is read after a later element's call that changes it (Q672)

| Field | Value |
|---|---|
| Stage / WP | found by P-262 (2026-12-13) |
| Depends on | — |
| Route | major |
| Spec | `compiler/backend/.../lower/ExpressionToStatementLowering.kt` (`hasClosureHazard`, `hasHoist` / `hasWork`, the `IrVararg` case of `value`); ADR on evaluation order if one exists |

> Verified 2026-12-13 in the main tree (sentinel scratch golden): the repro prints `[1, 1]`, Kotlin prints `[0, 1]`. Go: `fmt.Println(rt.ToString([]int{n, inc()}))`.

## Goal
The elements of a `vararg` literal (`listOf`, `arrayOf`, `mapOf` entries, any vararg call) are evaluated left to right as in Kotlin, also when an earlier
element reads a `var` (local captured by a lambda, top-level property, array element, field) that a later element's call changes.

## Repro
```kotlin
var n = 0
val inc = { n++; n }
println(listOf(n, inc()))   // Kotlin [0, 1], gokotlin [1, 1]
```

## Scope
- in: `hasClosureHazard` (and what else decides the spill) looks into the elements of an `IrVararg`, and into the key / value of an `a to b` element
  (as P-262's `value` does); a captured `var`, a `var` top-level property, an array element and a field read before a call; `mapOf("n" to n, "m" to inc())`
  (currently relies on Go's unspecified order inside a composite literal).
- out: plain call arguments (already handled).

## Acceptance criteria
- [x] golden `vararg_eval_order`: the repro, `arrayOf`, `mapOf` keys and values, a top-level `var`, an array element, a field; `.out` from Kotlin semantics
- [x] no temporary where no later element has a call (readable Go: existing goldens' `.go` unchanged unless they had the hazard; list any that change)
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: see the note)

## Notes
Found by the P-262 agent (Q672). `hasClosureHazard` looks at the arguments of a member access; the whole vararg is one argument, so a hazard between its elements is never seen.

## Completion note
- Date: 2026-12-13
- Summary: `ExpressionToStatementLowering` treats the elements of an `IrVararg` as operands. New `varargOperands` flattens a vararg the way the
  `IrVararg` case of `value` already did (an element, the array of a spread, the key and the value of a Kotlin `a to b`), and `value` now uses it.
  `hasHoist` and `hasWork` got a `visitVararg` that runs the existing `hasClosureHazard` over those operands, so `listOf(n, inc())` becomes
  `_t1 := n; []int{_t1, inc()}`. The `IrVararg` case of `value` then spills through the existing `operands` rule. The same holds for `arrayOf`,
  `intArrayOf`, `mapOf` / `mutableMapOf` (keys and values), `setOf`, a user `vararg` function (also a spread `*arr` before a later call), and
  nested literals.
  `readsClosureVar` (reads a call may change) now also counts a `var` field and a non-final `IrGetField`. A `var` field is a `var` member property
  read through its default getter with a backing field and no accessor methods, or the `var` property of a Go binding stub (a Go struct field,
  `cmd.Dir`). Before, `pair(b.v, b.inc())` was `Pair(b.V, b.Inc())` in plain call arguments too, and Go leaves that order unspecified. That bug is
  fixed here as well.
  `containsCall` no longer counts such a field read (`var` or `val`) as a call: it runs no code. The test for a getter that is a method
  (`d.W()`, a property of an open class or an interface, `lateinit`) is `GoNameRules.hasAccessorMethods`, moved from `GoNaming` so the lowering
  can ask it (`GoNaming.hasAccessorMethods` delegates). A getter that is a method is a Go call, which Go runs in order, so it is not spilled.
- Goldens whose `.go` changed (each one had a field read that Go may evaluate after a later call):
  - `dsl_builder`: `children = children + t.render()` / `+ build("head", init)`. It is now `_t1 := t.Children; t.Children = _t1 + t_.Render()`.
    A bare field operand next to a call is unspecified in Go.
  - `suspend_basic`: `n += twice(1)`. It is now `_t1 := c.n; c.n = _t1 + Twice(ctx, 1)`, the same shape.
  - `hashed_collections_usage`: `listOf(3) in idx.seen`. It is now `_t1 := idx.Seen; _t1.Has([]int{3})`, and later temporaries are renumbered.
    This one is conservative: `containsCall` counts the `listOf` literal as a call (Q675).
  - `nil_slice_copies`: `"${json(d.names)} ${d.names.size} ${json(d.ints)} ..."`. It is now `_t1 := Json(d.Names)`, `_t2 := len(d.Names)`.
    This one is conservative too: `readsClosureVar` looks into call arguments, as it always has for closure variables (Q675).
  No `.out` changed.
- Deviations: the plain-argument bug for fields is fixed here, which the brief allows. `GoNameRules.hasAccessorMethods` was moved from codegen
  (`GoNames.kt`).
- Findings: Q674 (silently wrong: `List` / `MutableList` element reads, `ml[0]`, before a later call, in plain arguments and varargs; needs
  a ticket), Q675 (readable Go: the two conservative points of the spill rule).
- Docs: `docs/dialect.md` (closures evaluation-order bullet, top-level property evaluation-order bullet). Docs site, not edited (left to the
  sentinel): `guide/functions-and-lambdas.mdx` line 81 needs the same addition (vararg / collection literal elements, `var` fields).
- Verification (agent, in its copy, one case per invocation): `goldenTest -Pcase=vararg_eval_order` pass. Without `-PupdateGolden` pass:
  `mapof_inline_entries`, `mixed_map_literal`, `inline_vararg`, `vararg_any_box`, `vararg_spread_copy`, `collections_map_set`, `everyday_calls`,
  `else_if_hoisted_condition`, `closure_capture`, `args_order`, `expr_order`, `select_hoisted_args`, `generic_nullable_t`,
  `top_level_iface_var`, `type_param_value_to_any`, `concurrent_sync`. Golden `.go` updated, stdout pass: `dsl_builder`,
  `hashed_collections_usage`, `nil_slice_copies`, `suspend_basic`. The full `goldenTest` was not run (sentinel gate).
