# P-414 · Build failures: generic `T?` of a primitive array, `when` temporary of mixed Go types, enum entry bodies, `runCatching` of Unit (Q589, Q808, Q196, Q1022)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md; the rows in docs/open-questions.md |

## Goal
Four constructs that stop the build today (loud, never silent) compile and run as Kotlin.

## Scope
- in: Q589: `uncheckedOrNull<ByteArray>(b)?.size`: `optResult` must read `.Value()` (or the nil-able form) for a primitive-array type argument, not `.Ptr()`. Q808: a value temporary of a `when` / `if` is typed by the Go types of its branches where they disagree with the IR type (`Int?` vs `List<Int>?`: use the common Go type, `any` if needed). Q196: `ClassLowering`, `DataClassLowering`, `NestedClassLowering`, `LocalObjectLowering` visit enum entry bodies (anonymous objects, nested classes, `init`, a `val extra = listOf(1, 2).sum()`), or a clear diagnostic per construct where Go cannot express it. Q1022: `runCatching { }` of a `Unit` block: `Unit` as a type argument of `rt.Result` (`Result[struct{}]`).
- out: new features beyond these four.

## Solution (decided with the owner 2026-12-19)
One golden per row (repros in the rows; /tmp/triage/r/ files may be gone, rebuild them from the row text).

## Acceptance criteria
- [x] goldens `generic_opt_primitive_array`, `when_temp_mixed_go_types`, `enum_entry_body_lowered`, `run_catching_unit` compile, vet clean, run as Kotlin
- [x] Q589, Q808, Q196, Q1022 closed
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: text proposed to the sentinel, published at the batch end)

## Completion note
- Date: 2026-12-20
- Summary:
  - Q589: `TypeMapper.hasNil` counts an array (`ByteArray`, `IntArray`, `Array<T>`: a Go slice whose nil is `null`, as `isNullableArray`), so `optResult`
    reads the `rt.Opt` of a generic `T?` result with an array argument as `.Value()` (`[]int8`), not `.Ptr()` (`*[]int8`). `toOpt` (the other user of
    `hasNil`) is unchanged for these arguments (`OptNil` / `Some` as before).
  - Q808: ExpressionToStatementLowering checks a branch value against where it goes (`misfits`: not a subtype of the target, not the `T?`-for-`T` of an
    elvis's temporary, not a type parameter, a different `TypeMapper.map`). A `val` / `var` whose type the branches fit takes them directly (declare-then-assign,
    also when its type is not the `when`'s); a value temporary of such a `when` is `Any?` (`var _t1 any`), read back with `as` the `when`'s type; a branch
    stored into a variable or returned with the `when`'s own type is `_t2 := <value as Any?>; x = _t2 as T` (`rt.AsPtrOrNilCast[int](_t2, "kotlin.Int")`,
    the JVM's checkcast; the frontend proved it cannot fail). Output equals the JVM's for all forms in the golden.
  - Q196: `ForLoopsLowering` gives every property initializer outside a function a stand-in owner (was: top-level only), so an inlined stdlib loop in an
    enum entry body property (`A { val extra = listOf(1, 2).sum() }`) and in a companion object property lowers. Anonymous objects and local classes in
    entry functions and `init` blocks, a subject `when`, destructuring and data classes in entry bodies already lowered (`LocalObjectLowering`,
    `LocalClassLowering`, `DataClassLowering` transform the whole file; `ClassLowering` turns entry `init` blocks into functions since P-21). An inner
    class of an entry body stays the one diagnostic at the class (Go has no struct for the entry to point to); Kotlin rejects a nested class there.
  - Q1022: an intrinsic's type argument goes through `TypeMapper.typeArgument` (`Unit` / `Nothing` -> `struct{}`, D9), and an operand of type `Unit`
    that is a call (or a coercion to Unit) is a statement before its call, the operand `Unit` (`Check(1, 1); rt.ResultSuccess[struct{}](struct{}{})`; a
    `Unit` property that is a field read is dropped). This also makes `println(f())` of a `fun f()` print `kotlin.Unit` after calling `f()`.
- Goldens: new `generic_opt_primitive_array`, `when_temp_mixed_go_types`, `enum_entry_body_lowered` (with a companion object property),
  `run_catching_unit` (each `.out` equal to the program compiled with kotlinc 2.4.21 for the JVM), `enum_entry_inner_class` (`.err`). Updated by design:
  `bytearray_any_boundary` (`maybe := UncheckedOrNull[[]int8](...).Value()`, was `.Ptr()`; same output).
- Deviations: docs site not edited in this tree (text proposed to the sentinel). Not covered: `getOrNull()` of a `Result<Unit>` (a `Unit?`, Q1056);
  `x in a..b` in a property initializer outside a function (Q1057, also top-level; written in an `init` block in the golden).
- Findings: Q1056, Q1057, Q1058 (dead `r.Value()` statement after an inlined `Result` extension, pre-existing). Q589, Q808, Q196, Q1022 closed (docs/close_questions.md).
- Verification: `goldenTest -Pcase=` and `goldenProdTest -Pcase=` for the five new goldens and `bytearray_any_boundary` -> pass; `goldenTest -Pcase=` of 133
  neighbours (enum, companion, generic `T?`, `when` / elvis / smart cast, `Result` / `runCatching`, `Unit`, channels / coroutines, inline, casts) -> pass;
  `:compiler:backend:test` -> pass.
