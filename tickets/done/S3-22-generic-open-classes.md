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
- [x] the golden `generics_open` covers an open generic class with an overriding subclass of a concrete and of a generic argument, and an abstract generic class
- [x] `./gradlew check :stdlib:checkStdlib` green; Definition of Done (CLAUDE.md) satisfied

## Notes
`ClassCodegen.supported` reports the case now (`generic open class ... S3-22`); `TypeMapper.classType` returns null for an open class with type arguments.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: generic `open`, `abstract` and `sealed` classes carry their type parameters through the ADR-0002 scheme. `ClassCodegen.declare0` puts the type parameters on the interface `Wrapper[T]`, the struct `WrapperBase[T]` (its `self Wrapper[T]` field), `initWrapper[T]` and `NewWrapper[T]`; a subclass embeds the instantiated base (`WrapperBase[int]` for `IntWrapper : Wrapper<Int>()`, `WrapperBase[T]` for `Sub<T> : Wrapper<T>()`, arguments from `superArguments`), so the selves, `super.f()` and the base `init` call (type arguments inferred from `&x.WrapperBase`) are the non-generic forms. `TypeMapper.classType` maps an open class with type arguments to `Wrapper[int]`; the two `supported()` rejections and the `userSuperclass` filter are gone. Golden `generics_open` (open generic with a concrete, a generic and a three-level subclass with a secondary constructor, an abstract generic class, a sealed generic class, `rt.Is` / `rt.AsOrNil` of `Wrapper[int]`); the open-class lines of `generics_unsupported` moved there (it keeps a generic member of a generic open class, Q12).
- Deviations from ticket/spec (+ ADR link): none; the ADR-0002/0003 scheme is extended, not changed (addendum at the end of ADR-0003). `x is Sub<*>` stays reported (Q113). Go's type check is stricter than the JVM: `Sub<String>` is not a `Wrapper<Int>` at `as?` (as for `Box`).
- Findings / open questions added to docs/open-questions.md: Q111 resolved; Q128 (overload names of an open generic class mangle every type parameter as `Any`).
- Verification: `./gradlew goldenTest -Pcase=generics_open` PASS; `./gradlew check :stdlib:checkStdlib` 107 passed, 0 failed (no existing golden `.go` changed); `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean.
