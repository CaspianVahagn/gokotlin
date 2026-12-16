# P-344 · Codegen from goktmark GM-07: `ArrayList` field as `[]T`, plain type assertion after `is`, `maxOf` as Go `max` (MK-33)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark GM-07 suggestions, `~/development/gokotlin/goktmark/docs/handoff/GM-07.md`) |
| Depends on | — |
| Route | major (codegen) |
| Spec | docs/dialect.md (collections, casts), plan §3 |

## Goal
Three codegen patterns that goktmark hit after GM-07 produce the Go a Go programmer would write.

## Scope
- in:
  - An `ArrayList` / `MutableList` property of a final class that is never reassigned (a `val`, never passed out as `MutableList` identity) is a `[]T` field in the owning struct instead of `*[]T` (one allocation instead of two). Must keep Kotlin identity semantics wherever the list object escapes (`val l = obj.items; l.add(x)` must still be seen through `obj.items`): the rule must be proven safe from IR, or the ticket reports why it is not and stops at a measurement.
  - After `if (x is T)` / `when (x) { is T -> }` the smart-cast use is a plain Go type assertion (`x.(T)` / a comma-ok switch) instead of `rt.As` with a name string, where the cast cannot fail.
  - MK-33: `maxOf(a, b)` / `minOf(a, b)` on `Int`, `Long`, `Double` (NaN rules!) compile to Go's builtin `max` / `min` where the semantics match (Double: Kotlin `maxOf` with NaN returns NaN, Go `max` too; -0.0 vs 0.0: check).
- out: struct values (P-332), zero-copy bytes (P-333), exported names of `internal` declarations (D22, ADR-0030: by design).

## Acceptance criteria
- [x] goldens `smart_cast_type_assertion`, `maxof_builtin` (new); affected goldens reviewed. `list_field_slice`: not made, the `ArrayList` field part stopped at the measurement (Q817), as the scope allows.
- [x] goktmark: the MK-33 site in `text/Value.kt` can use `maxOf` (`IntArray(maxOf(need * 2, 21))` is `make([]int, max(need*2, 21))`, golden `maxof_builtin`); allocs/op of `_data.md` measured by the sentinel after a release.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
GM-07 ranks these 4 (`ArrayList` field), 7 (type assertion) and 8 (MK-33) of its suggestions; 1-2 belong to P-332, 3 and 5 to P-333.

## Completion note (2026-12-16)
- Summary, three parts in the brief's order:
  1. MK-33: `kotlin.comparisons.maxOf` / `minOf` of `Int`, `Long`, `Short`, `Byte`, `Double`, `Float` are `@GoIntrinsic("max($0, $1)")` / `min` (were inline `if (a > b) a else b`); new three-argument forms of `Int` / `Long` / `Double` (`max($0, $1, $2)`). Go's builtin agrees with Kotlin (`Math.max`) on NaN and signed zeros, checked by running the golden (`maxOf(NaN, 1.0)`, both orders of `0.0` / `-0.0`, three-argument NaN / `-0.0`, `Float`). This fixes the old inline form, which returned the other operand for a NaN and `-0.0` for `maxOf(0.0, -0.0)`. Arguments are evaluated once, left to right (IntrinsicLowering; golden checks with a counter). Go's `max` of untyped constants is an untyped constant (`int` / `float64` by default), so a call whose arguments are all Kotlin constants and whose result is not `Int` / `Double` is converted (`int64(max(1, 2))`, `float32(min(1.5, 2.5))`; IrToGo `untypedBuiltinConstant`, also fixes `kotlin.math.max(3L, 4L)` which was an `int`). The generic `Comparable` forms now return the first argument on a tie (`>=` / `<=`, Kotlin's). FusionGate whitelists the three-argument forms.
  2. Plain type assertion after `is`: the smart casts were already Go assertions (`x.(T)`, the narrowed `_t1`, the type switch binding); what was left was an explicit `x as T` that a dominating test guarantees (fir2ir keeps it a `CAST` when `x` stays its declared type, e.g. `x: Shape` tested `is Rejecter`). New `codegen/GuaranteedCasts` (stateless object, per-file walk of the lowered IR) proves such casts: a stable `x` (regular parameter or `val` that no IR assigns, through `val y = x` aliases), a test `x is S` (`S` a subclass of the non-generic, non-null target) in the dominating branch condition / `&&` conjunct / `!(x !is S)`, the falsity of an earlier branch `x !is S` / `||`, or an earlier guard statement whose non-else branches all leave (`return`, `throw`, `break`, `continue`, `Nothing`); facts do not enter a class. IrToGo `typeOperator` emits a proven cast as the smart cast (`smartCastable`: an `any` / interface operand, a class or interface target without type parameters or a primitive / `String`; value classes, enums, Go structs, type parameters, boxes, bytes, iterables excluded). Golden `smart_cast_type_assertion`: `if`, guard with `return` and `throw` (`!(x is T)`), `&&`, `||`, later `when` branch, subject `when`, alias, lambda, subclass test, `String`; negatives (no dominating test, a loop over a list, a guard that does not leave, a `var`) keep `rt.As` and their `ClassCastException`.
  3. `ArrayList` field as `[]T`: not implemented; analysis and numbers in Q817. Go micro-benchmark (`/tmp`, the two shapes by hand): `*[]T` field 2 allocs / 32 B per empty object, `[]T` field 1 alloc / 24 B; with three appends 5 vs 4. goktmark's `_data.md` alloc profile (GM-07 state, `build/prof/mem-Data.out`, read only): the only list-owning object made per conversion is `LinkLabelStateStack` (2 allocs per conversion of ~19.6k); `parserImpl` / `contextImpl` / `Config` / the renderers are made per `Markdown`. A safe rule needs a module-wide per-property escape analysis and changes to the struct field, the constructor, `listValue`, the getter and `IntrinsicLowering` (receiver temp `_t1 := o.items`); not worth one allocation per conversion now, revisit with P-332 / GM-07 suggestion 5.
- Deviations: no `list_field_slice` golden (part 3 stopped, allowed by the scope). The generic `maxOf` tie rule and the constant typing of `kotlin.math.max` / `min` were fixed on the way (same functions / same builtin).
- Findings: Q817 (list field), Q818 (goktmark's `allReject` cast is not provable; smart-cast rewrite suggested; `rt.Is` + `x.(T)` double assertion), Q819 (pre-existing: `List.maxOf { Double }` selector forms skip NaN; `coerceAtLeast` / `coerceAtMost` of integers could be `max` / `min`).
- goktmark (not edited): the MK-33 site can use `maxOf`; `allReject` can be written with a smart cast (Q818).
- Docs: `docs/dialect.md` (collections: `maxOf` / `minOf`; Casts: the guaranteed explicit cast). Docs site pages to update by the sentinel: `../gokotlinDocs/src/content/docs/guide/` collections / stdlib page (`maxOf` / `minOf`) and the casts / smart casts page.
- Verification: `goldenTest -Pcase=maxof_builtin` PASS, `-Pcase=smart_cast_type_assertion` PASS, `everyday_calls`, `unsigned_more`, `math` regenerated (reviewed: `max(1, 2)` / `min` / `max(2.5, 1.5)` instead of folded / if-else forms, `>=` / `<=` of the generic form, `int64(min(3, 7))`) PASS; full `goldenTest` 568 cases PASS after the two regenerations; `:stdlib:checkStdlib` PASS; `:compiler:driver:test --tests gokotlin.driver.NestedClassesLeakTest` PASS. Launcher Go unchanged (no `maxOf` / guaranteed cast in `launcher/src`).

### Review round (2026-12-16)
- Q819 fixed: the `Double` selector forms `maxOf { }`, `minOf { }`, `maxOfOrNull { }` (`Everyday.kt`; no `Float` or `minOfOrNull` forms exist) fold with `best = maxOf(best, v)` / `minOf`, i.e. Go's `max` / `min` (Kotlin's `Iterable.maxOf`): NaN anywhere is NaN, `0.0` / `-0.0` in either order give `0.0` (max) / `-0.0` (min). Golden `maxof_builtin` extended (NaN in the middle, ±0 both orders, `maxOfOrNull` incl. empty). `coerceAtLeast` / `coerceAtMost` untouched (note in Q819).
- Probe of a `when` on a `var` subject: silently wrong when a branch reads the narrowed value and assigns the `var` (`switch v := v.(type)` writes the binding): Q820 with the reproducer, not fixed here.
- Verification: full `goldenTest` 566 passed, 2 failed (`everyday_calls`, `stdlib_collection_gaps`: exactly `if v > best { best = v }` -> `best = max(best, v)` of a `Double` selector, the intended fix), both regenerated and PASS, `maxof_builtin` PASS; `:stdlib:checkStdlib` PASS; NestedClassesLeakTest PASS.
