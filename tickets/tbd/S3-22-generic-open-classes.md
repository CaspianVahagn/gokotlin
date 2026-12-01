# S3-22 · Generic open, abstract and sealed classes (S3-13 follow-up)

| Field | Value |
|---|---|
| Stage / WP | S3-22 (follow-up) |
| Depends on | S3-13, S3-06 |
| Route | scout |
| Spec | docs/adr/0003-generics.md, docs/adr/0002-inheritance-lowering.md |

## Goal
Carry type parameters through the open-class scheme of ADR-0002 (Q111): `open class Wrapper<T>(val v: T)` and its subclasses.

## Scope
- in: `type Wrapper[T any] interface{ isWrapper(); ... }`, `type WrapperBase[T any] struct{ self Wrapper[T]; V T }`, `initWrapper[T any]`, `NewWrapper[T any]`; a subclass `class IntWrapper : Wrapper<Int>()` embedding `WrapperBase[int]` and a generic subclass `class Sub<T> : Wrapper<T>()`; overriding members whose types mention `T`; `super` calls; generic `abstract` and `sealed` classes.
- out: generic members of open classes (Q12, ADR-0003: they stay reported); variance conversions between instantiations (Q88).

## Deliverables
- `compiler/backend/.../codegen/ClassCodegen.kt` – type parameters on the interface, the struct, the `init` and `New` functions, `selves`, embedded base names and the `super` call
- `tests/golden/generics_open.kt` + `.out` + `.go` (new); the open-class lines of `generics_unsupported` move into it

## Acceptance criteria
- [ ] the golden `generics_open` covers an open generic class with an overriding subclass of a concrete and of a generic argument, and an abstract generic class
- [ ] `./gradlew check :stdlib:checkStdlib` green; Definition of Done (CLAUDE.md) satisfied

## Notes
`ClassCodegen.supported` reports the case now (`generic open class ... S3-22`); `TypeMapper.classType` returns null for an open class with type arguments.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
