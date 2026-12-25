# P-491 · A `T?` in the lambda of a `fun interface`, for a function type and for a `List<T?>` parameter

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-487 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
The uses of a `T?` whose Go is not type-correct today compile, or are a diagnostic with a position.

## Evidence (reproduced with 0.19.0-alpha, found by P-487)
Go that does not compile, three shapes:

- the lambda of a `fun interface` with a `T?`: `fun interface Src<T> { fun next(): T? }`, `val s = Src<Int> { 5 }`; `fun interface Cb<T> { fun on(x: T?): Boolean }`, `Cb<String> { it == null }`:
  `cannot convert (func() *int literal) to type srcFunc[int]`. A class that implements the interface is right since P-487
- a function type as the type argument: `fun <T> id(x: T?): T? = x`, `val f: (() -> Int)? = id<() -> Int>(::five)`, `f?.invoke()`: the `rt.Opt[func() int]` is read with `Ptr()` (a `*func() int`), but the
  nullable function is the Go func, whose nil is null. `TypeMapper.hasNil` does not know function types; `rt.OptNil` sees a nil func as null already
- a `T?` read in a declaration that also uses `List<T?>` (its own `T?` is the Go type `T`, ADR-0021): `class G<A>(val xs: List<A?>, val s: Src<A>) { fun f(): A? = s.next() }`: `s.Next().Ptr()` is a `*A`

## Scope
- in: the three shapes for results, parameters and properties. With an `Opt` form for function types, the diagnostic of P-487 for `class F : Source<() -> Int>` goes (golden `override_nullable_t_errors`)
- out: covariant overrides

## Acceptance criteria
- [x] goldens with the output of JVM Kotlin; what stays unsupported is a diagnostic with a position
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary, by shape:
  - `fun interface`: a lambda has the types of the method (`srcFunc[int](func() rt.Opt[int] { return rt.Some[int](5) })`; `IrToGo.samValue`, `TypeMapper.samOpt`), any other function value gets an adapter, evaluated
    once at the conversion (`samAdapter`). A function value with a wider parameter (`Fmt<String>(g)`, `g: (Any) -> String`) goes through the same place and compiles too
  - function types: `TypeMapper.hasNil` knows them (the Go func, whose nil is null). Overrides for one compile, the diagnostic of P-487 is gone
  - next to `List<A?>`: `A?` is the Go type `A` there, whose every instantiation has a nil, so the `rt.Opt[A]` of another declaration is read with `Value()` and written with `rt.OptNil`. No change of ADR-0021
- Also fixed: a `T?` for `T = Seg?` (a nullable value class with several properties) was read as a `**Seg` or the wrong Opt
- Still a diagnostic: a nullable type parameter as the type argument of a supertype (`class Z<A> : Source<A?>`). It needs a decision on ADR-0021, options in P-510
- Goldens: `fun_interface_nullable_t*`, `fun_interface_wider_function`, `nullable_t_function_type*`, `nullable_t_beside_list*`, `generics_nullable_struct_argument`, `override_nullable_t_errors`. Changed golden:
  `value_class_multi_field_nullable_members`, one line (`println` of a `T?` for `T = Segment?` reads the box, `rt.IfaceOrNil[any](gn.Opt().Value())`, same output)
- Deviations from ticket/spec: none
- Findings: P-508 (silently wrong, not new: a function `var` converted to a wider function type), P-509, P-510
- Verification: with P-487 (its completion note)
