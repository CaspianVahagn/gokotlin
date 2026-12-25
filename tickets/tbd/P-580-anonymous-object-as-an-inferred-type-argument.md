# P-580 · An anonymous object whose type is inferred as a type argument of an inlined call

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | P-550 |
| Route | major |
| Spec | docs/dialect.md (anonymous objects) |

## Goal
`fun objs(x: Int): List<P> = List(2) { i -> object : P { override fun next(): Int = x + i } }` compiles.

## Evidence (reproduced in lane C, 2026-12-25)
`unsupported: type kotlin.collections.MutableList` and `implicit cast from ObjsObj1 to objs.<anonymous>.<no name provided>`, two messages that name nothing of the program. Kotlin infers `List<<anonymous>>`; the inliner copies the
lambda with the class in it, and the types around the copy (`MutableList<..>` of `result`, the type of the inlined block) still name the class of the original lambda, which is in no file. Also without generics; the same for `xs.map { object : P { .. } }`
where no type is expected. It works with the type written: `List<P>(2) { .. }`.

## Scope
- in: the types that name the original class name the copy (`LocalObjectLowering` knows both, `attributeOwnerId`), with the type arguments of P-550; two copies of one lambda in one function
- in: at least a message that says to write the type, where it cannot be done
- out: a named local class (Q785)

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin: `List(n) { }`, `map { }`, `let { }`, a member of the object read through the inferred type, two calls in one function, a generic function
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
