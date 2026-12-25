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
- [x] Goldens with the output of JVM Kotlin: a function, a member, a nested object, a bound, `P<A?>`, a library package
- [ ] (dialect.md done, the site pages open, see the note) `docs/dialect.md`, `guide/generics.mdx`, `reference/not-supported.md`, `reference/agents.mdx`: the limit removed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: the lifted class of an anonymous object gets a copy of each type parameter that it, its captures, their bounds and the objects it makes use (`LocalObjectTypeParameters`); types that name the object keep only those arguments. The copy and the original have one Go name and one form of `T?` (`IrTypeParameter.capturedFrom`: `GoNaming.typeParam`, `TypeMapper.nullableFacts`). `comparable` follows a type parameter that is handed on (`TypeMapper.keyUses`), which the object of a `fun <T>` with a `mutableSetOf<T>()` needs; it holds for classes too.
- Also fixed, each Go that does not compile with and without type parameters: `val y = x` of a captured parameter in the struct literal, a captured `var` that the object only assigns, an argument of an inline function that its object captures. The object of an inline function that leaves no Go function is left out.
- Deviations from ticket/spec (+ ADR link): none. `this` of a generic open class stays reported (out of scope).
- Findings / open questions added to docs/open-questions.md: tickets P-580 (object type inferred as a type argument), P-581 (object in a default argument that reads a parameter: a diagnostic now), P-582 (`x as T?`, silently wrong), P-583 (`a > b` with a narrowed `T?`).
- Verification: goldens `anonymous_object_generic`, `anonymous_object_generic_uses`, `anonymous_object_generic_packages` (library header, an inline function), `anonymous_object_generic_unsupported`; existing golden changed: `supertype_nullable_t_errors` (the P-510 diagnostic is gone, a call shows the rule of ADR-0021). Output equal to JVM Kotlin.
- Docs site: not changed in this lane (shared sources in `../gokotlinDocs`); the text for its pages is in the report to the sentinel.
