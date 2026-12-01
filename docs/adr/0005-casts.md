# 0005 · Failed casts and type tests on Any

## Status

Accepted

## Date

2026-12-01

## Context

S3-06 ([ADR-0002](0002-inheritance-lowering.md)) lowered `x as T` to the bare assertion `x.(T)`, which panics with the Go runtime message
`interface conversion: ...`. S3-08 adds `Any` and primitives as operands and targets of `is` / `as` / `as?`, and the ticket asks that a failed `as`
panics with Kotlin's ClassCastException message. Spec 04 ("`is`/`as` on final class → `x.(*T)`") names the assertion itself as the shape.

## Decision

- A failed `x as T` is `rt.As[T](x, "T")` (`rt/cast.go`). It returns `x.(T)` when the assertion holds. Otherwise it panics with `rt.CCE(from, to)`,
  `ClassCastException: <from> cannot be cast to <to>`, where `from` is the Go type of `x` (`%T`), or `null` for a nil `x`, which is Kotlin's
  NullPointerException (`null cannot be cast to non-null type T`).
- A smart cast stays the assertion `x.(T)` (it cannot fail: the frontend checked the type). An `if (x is T)` narrows `x` to a comma-ok temporary
  (`if _t1, _t2 := x.(T); _t2 { ... }`), see S3-08.
- `x as? T` for a class or interface is `rt.AsOrNil[T](x)` as before; for a primitive it is `rt.AsPtrOrNil[T](x)`, because `T?` of a primitive is `*T`
  (D4 / S3-09).
- S4-01 / S4-03 make the panic a catchable `ClassCastException`; `rt.CCE` keeps its message.

## Consequences

- The generated code of an explicit `as` changes from `x.(T)` to `rt.As[T](x, "T")`. Only the explicit operator; smart casts and the `IMPLICIT_CAST` path are unchanged.
  The inheritance golden is updated for this line (S3-08).
- `docs/dialect.md` "Casts" documents the mapping; Q100 records the interim panic.

## Alternatives rejected

- Keeping `x.(T)` and letting S4-03 convert the Go runtime panic: the ticket asks for the ClassCastException message now, and a runtime error from
  the Go assertion does not carry the Kotlin type names.
- A `func() T { ... }()` closure per cast: a generic helper is one name, readable, and inlined by the Go compiler.
