# P-289 · Zero value of a reified type parameter: `var v: T` is Go's `var v T` (spec 08 X5)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | — |
| Route | major |
| Spec | docs/spec/08-stdlib-dsls.md#05-inline-reified-lambdas |

## Goal
An inline function with a reified `T` can declare an uninitialised target of `T` for Go to fill (`unmarshal(b, ptr(v))`).

## Scope
- in: scalars, `String`, collections and Go structs; a class `T` is rejected with a diagnostic (§0.5: its zero value is a nil pointer, `new(T)` skips Kotlin defaults)
- out: class targets

## Acceptance criteria
- [x] golden `reified_zero_value` + a negative golden for a class `T`
- [x] `docs/dialect.md`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
—
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note (2026-12-13)
- Summary: the Kotlin surface is `var v = zeroValue<T>()`, a bodyless `public inline fun <reified T> zeroValue(): T` in package `kotlin` (`stdlib/src/gokotlin/Interop.kt`, no import, next to `ptr`). Plain Kotlin cannot read an uninitialised `var v: T` and `lateinit` takes no primitive, so the spec's `var v: T` is spelled with the function (ADR-0050). IrToGo emits it: a variable initialised with it is Go's `var v T` (`var n int64`, `var names []string`, `var none *int64`), anywhere else `*new(T)`; a Go struct is the zero struct `v := &image.Point{}`. `codegen/ZeroValues.kt` decides which substituted types have a zero value that is a Kotlin value of them (primitives, `String`, read-only `List` / `Collection` / `Set` / `Map`, named Go number / slice types, Go structs, nullable types with nil as null) and rejects the rest with a diagnostic at the call site of the inline function (types of the program, nullable too; mutable collections; non-null `Any`, function types, arrays, named Go map / func types; generic Go types; an unsubstituted type parameter). A rejected call reached twice through one call site is reported once.
- Tests: golden `reified_zero_value` (Int, Long, Double, Boolean, String, `List<String>`, `Map<String, Long>`, `image.Point`, `time.Duration`, `Long?`, `String?`, `List<Int>?`, `Point?`; JSON `null`; an inline function over another; a shadowing caller variable; a loop; `try`; a lambda of `map`; elvis; a top-level property; the expression form `*new(int)` / `&image.Point{}`), golden `reified_zero_value_class` (diagnostics with the helper in another file, reported at the caller's line: `User`, `User?`, twice through `decodeTwice`, interface, enum, object, `MutableList`, `MutableMap`, `Any`, a function type, `http.Header`, `IntArray`, a `::decode` reference).
- Docs: ADR-0050 (+ index), `docs/dialect.md` (interop intrinsics table and a `zeroValue` paragraph), `docs/spec/06-go-interop.md` (intrinsics table), `docs/spec/08-stdlib-dsls.md` (X5 done), `stdlib/README.md` (a `zeroValue` caller declares `T` reified). Docs-site pages are left to the sentinel (outline in the major report).
- Findings: Q708 (`ptr` of a non-null Go struct / class variable lets JSON `null` store nil, pre-existing since P-152, documented), Q709 (a Go interface is no reified type argument for the frontend), Q710 (`*new(T)` readability; arrays and hash-keyed sets / maps rejected). Q681 is unchanged: the elements of a `List<User>` are still made by Go.
- Deviations: the surface is `zeroValue<T>()`, not a literal `var v: T` (ADR-0050, alternatives section).
- Verification: `goldenTest -Pcase=` `reified_zero_value`, `reified_zero_value_class`, `inline_member_generic_class`, `inline_member_generic_reified_safe_cast`, `inline_reified`, `inline_vararg`, `is_type_unrelated`, `reified_cast_primitive_operand`, `reified_casts`, `json_dsl`, `sql_dsl`, `slog_dsl`, `interop_unsupported`, `go_deref` pass; `:compiler:backend:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib` pass.
