# P-855 · A nullable `Pair` in a top-level property

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.4 |
| Depends on | - |
| Route | major |
| Spec | compiler/backend |

## Goal
This compiles, as the same code with a local does:

## Scope
```kotlin
fun one() = 1
val i = one()
val p = i to "a"
val pN: Pair<Int, String>? = if (i == 1) p else null
fun main() { println(pN) }
```
Today an internal error, `multiple-value ... in single-value context`.

- in: `Triple`, an entry, an `IndexedValue`, `when`, elvis; a companion object

## Acceptance criteria
- [x] golden with the output of JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: 2026-12-31)

## Notes
Found by the agent of P-828 (2026-12-30); not new in 0.22.3.

## Completion note

- Date: 2026-12-30
- Cause: the initializer of a top-level property that needs statements (`if`, `when`, elvis, `try`, an inlined function) becomes a Go function that is called at once. The compiler made it with the origin of a function of the program, so `PairResults` and `OptResults` gave it several Go results, for one variable. Not only nullable: any `Pair` or `Triple` from such an initializer failed.
- Fix: the function has an origin of its own, `GoktOrigins.INITIALIZER`, set in `ReturnableBlocks` and `ExpressionToStatementLowering`; `OptResults` leaves it out, `PairResults` takes only functions of the program. `var PN = func() (int, string, bool) {...}()` is now `var PN = func() *rt.Pair[int, string] {...}()`.
- An entry and an `IndexedValue`, `when`, elvis, `try` and a companion object are checked; a value class with several properties (`rt.Opt[Point]`) had the same fault and is fixed.
- Goldens `property_initializer_tuple`, `property_initializer_value_class`. The JVM refuses a value class with several properties, so the `.out` of the second comes from the JVM with `data class` in its place.
- Finding, not fixed (older, another cause): a nullable value class with several properties as a `val` of a companion object that is initialised lazily, or as a property of an enum, is an internal error.
- Deviations: none.
- Verification, P-854 to P-856 together after the last change of the compiler: full `goldenTest` 1305 passed, 0 failed, 0 skipped; `:compiler:backend:test` 60, `:compiler:driver:test` 361 (2 skipped), 0 failed; `compareJvm -Pseed=1`: 990 programs, 976 the same, 6 refused as documented, 8 different with known causes, none new; `gofmt`, `go vet` and `go test` in `rt`. The new goldens also with `--prod`. Not run: full `goldenProdTest`, `e2eTest`, `launcherCheck`, the sample projects. The docs site is not changed here.
