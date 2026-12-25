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
- [ ] Golden with the output of JVM Kotlin: `T` = `String?`, `Int?`, a class, null, a value of another type (the exception)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
