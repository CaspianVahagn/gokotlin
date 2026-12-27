# P-776 · `chunked(2) { 5 }` leaves an unused `slices.Clone`; `xs as Iterable<Int>` of a `List<Int>` is refused

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (transforms, casts) |

## Goal
Two small gaps found by P-768 and its review.

## Evidence
1. `listOf(1, 2).chunked(2) { 5 }` and `windowed(2) { 5 }`, where the lambda does not read the window: `go vet` reports `result of slices.Clone call not used`. The same on `28fdbb99`.
2. `listOf(1) as Iterable<Int>`: `unsupported: as Iterable<Int> of a value of type List<Int>: a value of this type cannot be tested for or cast to another type at run time`. The cast is to a supertype, always succeeds (Kotlin warns that it is not needed) and is what a declared type does.

## Scope
- in: 1. no clone where the window is not read; 2. a cast to a supertype that is known at compile time is the conversion of a variable of that type (`exprAs`), also `as?` and for `Collection`, `Iterator`, `Comparator`
- out: casts that need a test at run time

## Acceptance criteria
- [x] Both give the result of JVM Kotlin, normal and `--prod`, vet clean; goldens hold them
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-27)

- A dropped `slices.Clone` of a sub-slice with plain bounds is no statement (`discarded` in `IrToGo.kt`): the unread window of `chunked` / `windowed`.
- `as` / `as?` to a supertype by the declarations (class and type arguments by variance, `isUpcast`) that would be refused is now the conversion of `exprAs` (`staticUpcast`): operand once, `null as T` through `rt.NotNil*`, a variable of the cast is declared at its own type (`goValueType`). Casts that already compiled are unchanged.
- Limits: what a variable of the type refuses is refused (a `Set` as a `Collection`); a range written as the operand (`(1..3) as Iterable<Int>`) stays a diagnostic of the range lowering (P-779).
- Docs: `docs/dialect.md`, `CHANGELOG.md`. Goldens `chunked_unread_window`, `casts_supertype`, `casts_supertype_nullable` (outputs from JVM Kotlin, normal and `--prod` compared, vet clean).
