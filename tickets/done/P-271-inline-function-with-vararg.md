# P-271 · Any call of an inline function with a `vararg` parameter fails: `unsupported: vararg outside of a call` (DSL spec X1)

| Field | Value |
|---|---|
| Stage / WP | found by the stdlib DSL planning probes (2026-12-13), `docs/spec/08-stdlib-dsls.md` X1; blocks every DSL helper with `vararg args` (sql, exec, slog) |
| Depends on | — |
| Route | major |
| Spec | `compiler/backend/src/main/kotlin/gokotlin/backend/IrToGo.kt:2259` (the diagnostic); varargs lowering; docs/dialect.md (functions, inline) |

> Verified 2026-12-13 on v0.7.0-alpha (sentinel repro).

## Goal
A user (or stdlib/ext) `inline fun f(vararg xs: T)` can be called; the inlined body sees `xs` as a Go slice.

## Repro
```kotlin
inline fun twice(vararg xs: String): Int = xs.size * 2
fun main() { println(twice("a", "b")) }
```
`error: unsupported: vararg outside of a call` at the call.

## Scope
- in: after inlining, the `IrVararg` argument becomes the value of the parameter's temporary (`xs := []string{"a", "b"}`) instead of only being legal as a call argument; spread (`*arr`), empty call, mixed with lambdas (`inline fun f(vararg xs: Int, block: (Int) -> Unit)`), a `vararg` forwarded to a Go `...` call inside the inline body (`fmt.Println(*xs)` style) without a copy where possible; reified + vararg.
- out: non-inline vararg (works).

## Acceptance criteria
- [ ] golden `inline_vararg`: the repro, empty call, spread, forwarding to a Go variadic and to another Kotlin vararg function, with a lambda parameter; readable Go (no dead temporaries)
- [ ] the diagnostic stays for whatever remains unsupported, with `.kt:line:col`
- [ ] docs/dialect.md
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-13
- Summary: The inliner leaves the `IrVararg` argument of an inline function as the initializer of an argument temporary (`tmp0` of the `INLINE_ARGS_CONTAINER`, read by the parameter's variable). `IrToGo.expr0` now prints an `IrVararg` as a value of its array type (`varargValue`, next to `sliceOf` in `compiler/backend/.../IrToGo.kt`) instead of reporting `vararg outside of a call`: the elements through `sliceOf` (converted to the element type as for any vararg call: boxes, `rt.AnyOrNil`, widening), so `twice("a", "b")` is `_t1 := []string{"a", "b"}`, `twice()` `_t1 := []string{}`, a mix `append(append([]string{"x"}, arr...), "y")`. A single spread `*arr` is `slices.Clone(arr)`, because Kotlin's vararg array is always a new one (`zeroFirst(*ints)` writes `_t8[0] = 0` and `ints` is unchanged); a spread of another Go element type is the widened copy `rt.WidenList[any](arr)` with no second clone. Inside the body `*xs` forwarded to a Go variadic (`fmt.Sprint(_t14...)`) or to a Kotlin vararg function that only reads it (`Sum(_t12...)`) goes on without a copy (the existing call path). `ReturnableBlocks.collapse`: an unread vararg argument (`ignore(tag("i").length, *intArrayOf(..), 3)`) is no slice statement but the elements (the spread's array) that have an effect, in order. The fix is the general "vararg as a value" in the emitter rather than an inliner special case: the inliner already produces the right shape (one temporary, evaluated once, in order), only the emitter refused it, and any later IR that holds a vararg as a value now prints the same way.
- Deviations from ticket/spec (+ ADR link): the temporary is `_t<n>`, not `xs` as in the ticket's illustration: every non-trivial inline argument is an `_t<n>` local (dialect.md "Arguments are evaluated once ... `_t<n>`"), and naming argument temporaries after the parameter would change every inline golden. A spread at the call of an inline function always copies (Q671). No ADR.
- Findings / open questions added to docs/open-questions.md: Q671 (the spread clone at an inline vararg call is never elided, an allocation only). An unread vararg element that is an enum entry hits Q667 (`isPure` lacks `IrGetEnumValue`), same as any unread inline argument.
- Verification:
  - `goldenTest -Pcase=inline_vararg` (new: repro, empty call, spreads alone and mixed with effects in order, write through a spread copy, forwarding to Kotlin `sum(*xs)` and Go `sprint(*xs)`, lambda parameter incl. empty call and spread, reified, generic `<T>` inside a generic function, `Int?` / `Any?` boxes, extension receiver, non-last vararg, named `xs = arr`, default value, nested inline forwarding, unread argument) -> PASS; `.out` checked by hand against Kotlin semantics.
  - `goldenTest -Pcase=inline_vararg_unsupported` (new: an `Array<List<Int>>` spread into an inline `vararg xs: Iterable<Int>` keeps the P-224 diagnostic at `.kt:8:21`) -> PASS.
  - one by one, PASS: `vararg_any_box`, `go_nullable_vararg`, `vararg_spread_copy`, `vararg_spread_widen`, `vararg_spread_widen_unsupported`, `type_param_vararg_iface`, `inline`, `inline_discard`, `inline_returnable_tail`, `inline_nonlocal_return`. No other golden `.kt` has both `inline fun` and `vararg`.
