# P-856 · `compareTo` of a `Comparable<T>`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.4 |
| Depends on | - |
| Route | major |
| Spec | compiler/backend |

## Goal
`val c: Comparable<Int> = 5; println(c.compareTo(3))` works, also as `c < 3`. Today: `Comparable.compareTo() has no Go mapping`, without a way out.

## Scope
- in: a primitive, a `String`, an enum and a class of the program behind the `Comparable<T>`; `T` a type parameter; `compareValues(a, b)`, `minOf` and `sortedBy` with such values
- out: code that knows the type today stays as it is

## Acceptance criteria
- [x] golden with the output of JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: 2026-12-31)

## Notes
Found by the agent of P-828 (2026-12-30); not new in 0.22.3.

## Completion note

- Date: 2026-12-30
- Cause: a `Comparable<T>` is a Go `any`, and `compareTo` had no Go form for it. An interface or abstract class that only inherits it (`interface Shape : Comparable<Shape>`) has no Go method either.
- Fix: `rt.CompareTo(c, b)` in `rt/compare.go`, written by `IrToGo.comparableCall` for `compareTo` and the four operators: a type switch that calls the `CompareTo` of a class, else the order of the number, `String` or enum, with the number that Kotlin gives. Code that knows the type is unchanged.
- Found on the way in `rt.Compare` and fixed there, because the new calls reach it: a class that inherits `compareTo` from its base class threw a `ClassCastException` in `sorted()`, `maxOf` and generic functions; a value class whose `compareTo` takes an interface was **silently** ordered by its number.
- These two cases look the method up by reflection (`MethodByName`), since Go has no type for a method with any parameter: about 1.2 microseconds and 6 allocations for each comparison. Every other value is decided before that. `rt.Compare` got direct cases for the small, unsigned and `Float` types, so that the new check costs them nothing: they are four times faster (11 to 3 ns). Old against new, interleaved, 28 runs each on a loaded machine: `Int`, `String`, `Double`, enum, class and value class between 0.90 and 1.04, the same allocations. A small binary that compares grows by 20 KB if it also uses `==` on `Any`, up to 190 KB if it did not link that part of `reflect` before.
- Goldens `comparable_compare_to`, `comparable_of_wider_type`; `TestCompareTo` in `rt`; a test in `HeaderLibraryRoundTripTest`.
- Still a diagnostic, with its way out as before: `x as Comparable<Any>`.
- Deviations: none.
- Verification, P-854 to P-856 together after the last change of the compiler: full `goldenTest` 1305 passed, 0 failed, 0 skipped; `:compiler:backend:test` 60, `:compiler:driver:test` 361 (2 skipped), 0 failed; `compareJvm -Pseed=1`: 990 programs, 976 the same, 6 refused as documented, 8 different with known causes, none new; `gofmt`, `go vet` and `go test` in `rt`. The new goldens also with `--prod`. Not run: full `goldenProdTest`, `e2eTest`, `launcherCheck`, the sample projects. The docs site is not changed here.
