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
- [ ] Both give the result of JVM Kotlin, normal and `--prod`, vet clean; goldens hold them
- [ ] Definition of Done (CLAUDE.md) satisfied
