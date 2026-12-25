# P-550 · An anonymous object that uses a type parameter of the declaration around it

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | P-510 |
| Route | major |
| Spec | docs/dialect.md (anonymous objects); ADR-0021 |

## Goal
`fun <T> of(xs: List<T>): P<T> = object : P<T> { override fun next(): T = xs.last() }` compiles, also in a member of a generic class.

## Evidence (reproduced with 0.19.0-alpha)
The object is lifted to a type of its file (`LocalObjectLowering`), whose struct has no type parameters: `type mkObj1 struct { xs []C }`, Go that does not compile (`undefined: C`). Since P-510 it is a diagnostic at the
object (`AnonymousObjects.analyze`, golden `supertype_nullable_t_errors`): "anonymous object that uses the type parameter `C` of the enclosing function".

## Scope
- in: the lifted class gets a copy of each type parameter that it (or an object that it makes) uses, its types are remapped, its constructor call passes the arguments; captured values (`xs List<T>`), `this` of a generic final class as `outer *Box[A]`
- in: `A?` in it: the copy and the original agree about ADR-0021's rule (`TypeMapper.nullableUses` follows a parameter that is handed on)
- out: `this` of a generic open class (reported, S3-29); a named local class that captures a type parameter (Q785)

## Acceptance criteria
- [ ] Goldens with the output of JVM Kotlin: a function, a member, a nested object, a bound, `P<A?>`, a library package
- [ ] `docs/dialect.md`, `guide/generics.mdx`, `reference/not-supported.md`, `reference/agents.mdx`: the limit removed
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
