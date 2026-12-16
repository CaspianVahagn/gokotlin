# P-353 · **Silently wrong.** Constants lose their Go type where Kotlin's type is `Comparable<*>` (Q826)

| Field | Value |
|---|---|
| Stage / WP | follow-up of P-352 |
| Depends on | — |
| Route | drone (one-line rule change + golden) |
| Spec | docs/dialect.md (Casts, `Any`), ADR-0019 not involved |

## Goal
A `Long`, `Float`, `Short`, `Byte` or unsigned constant stored where Kotlin's type is `Comparable<*>` (Go `any`) keeps its Go type, as it already does for `Any`.

## Scope
- in: the typed-constant rule of `exprAs` in `compiler/backend/src/main/kotlin/gokotlin/backend/IrToGo.kt` ("an untyped constant ... keeps its type in an `any`"): test `TypeMapper.isGoAny(expected)` (or the `anyType` predicate) instead of `isAny || isNumber`.
- out: Q827 (static `Double.toShort()` conversion, with Q209).

## Deliverables
- `IrToGo.kt` rule fix
- golden case (new or extended) with `val v: List<Any?> = listOf(4L, 5.5f, 7u, null)` style inference, plus `mapOf("a" to 1L, "b" to "x")`

## Acceptance criteria
- [ ] `listOf(4L, 5.5f, 7u, null)` gives `v[0] is Long == true`, `v[2] is Int == false`, `v[1] is Float == true`
- [ ] no existing golden output changes (Go diffs only where a constant gains its type)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-352 (Q826). The golden `is_number_type` writes `listOf<Any?>` to avoid it; it can switch back to inference once fixed.
