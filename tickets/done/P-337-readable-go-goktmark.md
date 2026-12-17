# P-337 · Readable Go: `&&` with inline property calls, default lambda of an inline function, top-level `val` temporaries, `getOrPut` as statement, lazy init (MK-27..MK-32)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | major (lowerings, like P-320) |
| Spec | CLAUDE.md DoD 3 (readable output) |

## Goal
Five shapes from goktmark produce the Go a person would write.

## Scope
- in:
  - MK-27: `a && line[1] == '-'.b` (`inline val Char.b`) is lowered to `var _t bool; if a { _t = ... } else { _t = false }` although the inlined body folds to a constant; keep `a && b` when the inlined body is one expression.
  - MK-28: the default value of an inline function's lambda parameter (`configure: S.() -> Unit = {}`) becomes `block := func(...) {}; block(x)`: inline it like a lambda argument (empty → nothing).
  - MK-29: a top-level `val` passed to an inline function is copied to `_t1 :=`; treat it like a local `val`.
  - MK-30: `m.getOrPut(k) { v }` as a statement leaves `_ = m[k]`.
  - MK-31: `a ?: B().also { a = it }` → three temporaries; emit `s := a; if s == nil { s = B(); a = s }`.
  - MK-32: `opts.forEach { }` inside `apply { }` copies the parameter (`_t2 := opts`, 7 sites in goktmark); `for (o in opts)` ranges over `opts` directly.
  - MK-35 (added 2026-12-16 from goktmark GM-08, not started): `list.addAll(array)` (P-335) is a loop of single `append`s; emit `*l = append(*l, arr...)` (and `addAll(list)` the same).
  - a `mapOf(KindA to f, KindB to g, ...)` with many entries is one very long Go line (`gen/goktmark/renderer/html/Html.go`); one entry per line, as gofmt keeps a multi-line composite literal.
- out: —

## Acceptance criteria
- [x] goldens per shape (new `readable_*` cases), `-PupdateGolden` diff reviewed: no other golden worse.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-337, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

## Completion note (2026-12-16)

Every shape is readable now, with the same behaviour; the `.out` of every golden is unchanged.

- MK-27 (`ReturnableBlocks`): an inlined body, or the block of an inline call's arguments, that is one expression of the call's type is that expression, so `a && line[1] == '-'.b` stays `a && int(line[1]) == ...`. A cast to a type with the same Go type (`vs` smart-cast from `Set<K>?` to `Set<K>`) gives an argument variable no copy (`sameGoCast`), so `vs == null || key !in vs` is `vs == nil || !rt.HasKey(vs, key)`.
- MK-28 (`ReturnableBlocks.betaReduce`): a lambda with an extension receiver, the default value of an inline function's parameter included, is beta-reduced like a lambda argument. An empty one is gone. A receiver variable that is still there is named after its type (`receiverName`), not `this`.
- MK-29 (`LowerUtil.stableTopLevelVal`, used by `ReturnableBlocks.collapse` and `ExpressionToStatementLowering.isPure`): a top-level `val` of a user file is not copied to a `_t` when it has a backing field, the default getter, is final, is not `lateinit` / `expect` / `external` / delegated, and is from the same package (collapse only). It is also not copied when no local of the inlined body has its name (case-insensitive, conservative). A `var` and a custom getter are still copied.
- MK-30 (`ExpressionToStatementLowering.hasNoEffect`): a map index read (`mapIndexForm`) whose arguments have no effect is dropped as a statement.
- MK-31 (`ExpressionToStatementLowering`, `elvisAssign` / `elvisIntoVal` / `elvisValue`): an elvis whose left side is nil-able in Go (pointer of a program class or interface, slice, map, Go interface; no box, no type parameter) and read only by the test and the result reuses its variable. A `val` (or temporary) initialised by it takes the left side and is assigned in an `if` (`l := s.Src; if l == nil { l = &[]string{}; s.Src = l }`). Any other position reuses the temporary (`_t1 := e.Cause(); if _t1 == nil { _t1 = e }`). The `.also { a = it }` temporary of the right side becomes the variable itself (`aliasedTail`). Reads of the retyped `val` after the `if` keep the non-null type through an implicit cast. A `return a ?: B().also { a = it }` does the same.
- MK-32 (`ExpressionToStatementLowering.copySource`): a `vararg` parameter (`Array<E>`) viewed as `List<E>` of the same element type is not copied.
- MK-35: new stdlib overload `@GoIntrinsic("append($0, $1...)", into = "$0") MutableList<E>.addAll(elements: Array<E>)` (invariant: Go has no `[]*Derived` to `[]Base`). The `Array<out E>` form keeps the loop. `InlinePhase.VarargAddAll` retargets `addAll(varargParam)` to it when the vararg element type is `E`, because a vararg parameter is typed `Array<out E>`. `addAll(collection)` of a list already was one `append`.
- Long map literal (`goast.Printer`): a map composite literal of key/value entries longer than 80 characters, or with an entry over several lines, prints one entry per line with trailing commas. Values sit in gofmt's column (gofmt's alignment rule: entries over 40 characters or with a ratio over 2.5 to the geometric mean break the column). `PrinterTest.longMapLiteralOneEntryPerLine`.

Golden diff categories (`-PupdateGolden`, 25 existing goldens, all `.out` unchanged):
- top-level `val` no longer copied (`list_plus_list`, `top_level_collection_init`, `top_level_iface_var`, `reified_casts`, `concurrent_context`, `fs_dsl` `EmbeddedFiles`)
- vararg parameter ranged directly (`vararg_any_box`, `vararg_spread_widen`, `type_param_vararg_iface`, `type_param_nonscalar_box_into_iface`, `nullable_value_class_into_iface`)
- one-expression inline bodies inlined into the use (`array_collection_ops`, `collection_transforms`: `range []int{it, it * 10}`; `nullable_collections_more`, `nullable_mutable_list_safe_call`, `inline_pair_escape`: one copy less)
- elvis temporary reused (`exception_super_expression`, `vararg_empty_nullable_array`)
- `addAll(array)` one append (`stdlib_primitive_array_ops`)
- map literal one entry per line (`collection_literal_at_expected_type`, `go_nil_slice_into_nullable`, `map_data_class_keys`)
- `//line` columns only: `try_catch_more`, `use_go_closer`, `use_tail`. The statement inside the lambda of `use` / `guarded` now maps to the column of the lambda body's expression, not to the call, and one redundant directive is gone.
- renumbered `_t<n>` in the rest of these files.

Launcher: `launcherSync` rewrote 19 files in `gokt/` with the same categories (top-level constants read directly, `||` / `&&` chains instead of `var _t bool` ladders, `range` over call results, renumbering). `gofmt -l` and `go vet` are clean.

Left (Q rows): `Q830` (a nullable boxed key in `||` keeps the `if`), `Q831` (`var x = a ?: b` and `?: return` keep their form), `Q832` (`into` intrinsic on a property receiver copies the pointer). The goktmark workarounds at the `MK-nn` sites and its README rows are not touched (brief: goktmark read only). That and `scripts/parity.sh` are a follow-up for the sentinel.

Deviations: no ADR. MK-31 applies to every elvis of a nil-able Go value, not only `also`. MK-35 adds a public stdlib overload. A `-Werror` "Cast is redundant" was fixed along the way.

Verification:
- `goldenTest -Pcase=readable_*` (8 cases): green
- `:stdlib:checkStdlib`: green
- `:compiler:backend:test`, `:compiler:goast:test`: green
- `:compiler:driver:test --tests gokotlin.driver.NestedClassesLeakTest`: green
- `launcherSync && (cd gokt && gofmt -l . && go vet ./...)`: clean
- full `goldenTest` (no update, after the last compiler edit): 585 passed, 0 failed (the 8 new cases included)


### Addendum (2026-12-17, Q852)
The public overload `MutableList<E>.addAll(Array<E>)` from MK-35 broke builder inference: in goktmark's `buildList { addAll(opts) }` with an `Array<out T>`, the element type was inferred as a captured `out` type. The overload is gone, and `addAll(Array<out E>)` is again the only form, as in Kotlin. `InlinePhase.ArrayAddAll` (formerly `VarargAddAll`) points the call at the hidden intrinsic `appendArray` (`@Deprecated(level = HIDDEN)`) when two things hold:
- the array's element type is the list's `E`;
- its Go type is declared: an invariant `Array<E>`, or an `Array<out E>` that is a parameter of a named non-inline function, a field, or a final default getter.

Calls inside `inline` functions and inside already-inlined bodies keep the loop. A local `val a: Array<out Shape> = circles` is `a := circles`, a `[]*Circle`, and keeps the loop. New golden `addall_array_builder_inference`. Full `goldenTest`: 599 passed. goktmark builds with the tree compiler.
