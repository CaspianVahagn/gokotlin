# P-582 · **Silently wrong.** `x as T?` where `T?` is the Go type `T` fails for a value

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | P-510 |
| Route | scout |
| Spec | ADR-0021; docs/dialect.md (casts to a type parameter) |

## Goal
`x as T?` in a declaration that uses `T?` as a type argument gives the value for `T = String?`.

## Evidence (reproduced in lane C, 2026-12-25)
`class Q<T>(val x: Any?) : P<T?> { override fun next(): T? = x as T? }`, `Q<String?>("c").next()` throws `ClassCastException: string cannot be cast to T`; Kotlin gives `c`. In such a declaration a `T?` is the Go type `T` (ADR-0021), here `*string`,
and the `any` holds the `string`. Found by P-550 (an anonymous object that is a `P<T?>` has the same rule), also before it.

## Scope
- in: `as T?`, `as? T`, `as T`, `is T` of an `Any?` where `T` may be a box (`*string`, `*int`): the value of the box counts
- in: a class of the program and a null keep working

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin: `T` = `String?`, `Int?`, a class, null, a value of another type (the exception)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: `rt.assert` finds a value in the box of a `T` that is a pointer (`*string` of `T = String?`), so `as T?`, `as? T`, `as T` and `is T?` agree with the JVM in a declaration where `T?` is the Go type `T` (ADR-0021). `x as T` with a nullable bound lets null pass (`rt.AsParam`, `Opt.Cast`); `T : Any` keeps the `NullPointerException`. `E as E?` and `V is V?` of a value class or an enum compile. Go reflection is used in `rt` only, on the slow path after the plain assertion failed; none in generated code.
- Deviations from ticket/spec (+ ADR link): none.
- Findings / open questions added to docs/open-questions.md: none.
- Goldens: `cast_nullable_type_parameter`, `cast_nullable_type_parameter_forms`, `cast_nullable_type_parameter_packages`; existing goldens changed: `rt.AsView[T]` is `rt.AsParam[T]` (see the report). The regression of P-551 that the sentinel's golden run found is P-585.
- Verification: output equal to JVM Kotlin, normal and `--prod` (probes and goldens); the related goldens, `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:checkStdlib`: see the report. The full `goldenTest` runs with the sentinel.
- Docs site: not changed in this lane (shared sources in `../gokotlinDocs`); the text for its pages is in the report to the sentinel.
