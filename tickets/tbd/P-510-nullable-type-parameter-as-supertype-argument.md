# P-510 · `A?` as the type argument of a supertype (`class Z<A> : P<A?>`)

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-491 |
| Route | research |
| Spec | docs/dialect.md |

## Goal
Decide what `A?` as the type argument of a supertype is in Go (ADR-0021), and make every use of it compile or a diagnostic.

## Evidence (reproduced with 0.19.0-alpha)
Two outcomes today:

- `interface P<T> { fun next(): T }`, `class Z<A>(val xs: List<A>) : P<A?> { override fun next(): A? = xs.firstOrNull() }`, `val p: P<Int?> = Z(listOf(4))` is Go that does not compile: `Next() rt.Opt[int]` against `P[*int]`
- the same with `fun next(): T?` is a diagnostic at the override (P-491, golden `override_nullable_t_errors`)

`A?` is an `rt.Opt[A]` in `Z`, while a user of `Z<Int>` sees `P<Int?>`, whose Go type is `P[*int]`. In a member signature or a body `P<A?>` counts as a nested use of `A?`, so `A` is the Go type itself and the
instantiation must be nullable (`Z<Int?>`); the list of supertypes is not looked at (`TypeMapper.nullableUses`).

## Scope
Options:

1. **The supertypes count as a nested use too.** `Z<Int?>` compiles everywhere, `Z<Int>` is the documented diagnostic of ADR-0021. Small. A program that uses `Z<Int>` only through its class, which works today, gets the diagnostic
2. **Convert at the boundary:** `Z[int]` implements `P[rt.Opt[int]]`, and a `P<Int?>` made from it is wrapped. An adapter object per conversion, `===` and casts need care
3. **A diagnostic at the class** for `P<A?>` with a non-nullable argument at each instantiation: as 1, but only where the value is used as a `P`

## Acceptance criteria
- [ ] an ADR-0021 amendment, accepted by the owner; goldens for the chosen form
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
