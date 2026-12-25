# P-510 · `A?` as the type argument of a supertype (`class Z<A> : P<A?>`)

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-491 |
| Route | major |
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
Decided by the owner on 2026-12-25 (ADR-0021, amendments):
- in: a `A?` in the type arguments of a supertype counts as a nested use (`TypeMapper.nullableUses`): `Z<Int?>` compiles everywhere, `Z<Int>` is the diagnostic of ADR-0021 with the way out
- in: `P<List<A?>>`, a supertype of a supertype, `object : P<A?>`, `I<A?> by b`, a library package
- out: a wrapper at the conversion

## Acceptance criteria
- [ ] Goldens for the accepted forms and the diagnostic; **Breaking** in the changelog
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
