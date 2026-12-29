# P-821 · `withIndex()` of a `val` that holds a map view is an internal error

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.1 or later |
| Depends on | P-814 |
| Route | major |
| Spec | ADR-0064, docs/dialect.md (map views) |

## Goal
The program compiles and prints what the JVM prints.

```kotlin
fun main() { val m = mapOf(1 to 2); val vs = m.values; val ws = vs.withIndex(); println(ws.fold(0) { a, (_, x) -> a + x }) } // JVM 2
```

Today: `internal error ... in call to rt.IndexedIterable, type []int of vs does not match rt.Iterable[T]`.

## Scope
- in: the same for `m.keys` and `m.entries`, for a `Set` and an `Array` in a `val`, and for `ws` passed on or walked twice
- out: `withIndex()` of a list as a lazy value (P-815)

## Acceptance criteria
- [x] Goldens with the forms above, same output as the JVM, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-814 (2026-12-29); the same with 0.22.0-alpha.

## Completion note

- Date: 2026-12-29
- Cause: the argument of an intrinsic was written as it is. For the `Iterable` receiver of `withIndex()` that is a slice or a Go map, where `rt.IndexedIterable` takes the interface. At the call `m.values.withIndex().fold` no value is made, which hid it.
- Summary: `intrinsicArg` converts an argument whose parameter is an `Iterable` as every other place does (`exprAs`): `rt.SliceIterable`, `rt.SetIterable`, `rt.SetIterableBy`, or the value itself. `withIndex` is a known operation of sets of data classes (`MapKeys`) and of hashed sets (`HashedCollections`), which refused it. This holds for every intrinsic with an `Iterable`, now and later (P-815). Also a property, a parameter, a type parameter `C : Collection<T>`, a nullable receiver after `?.`, and `ArrayDeque`.
- Golden: `with_index_of_view_val`, output from JVM Kotlin 2.5.0. No existing golden changed.
- Deviations: none.
- Limits, unchanged: `val vs = m.values` is a copy of the values, so a later write to `m` is not seen.
- Verification: full `goldenTest`, for P-812, P-821 and P-822 together: 1255 passed, 2 failed (the goldens `nullable_range` and `sequence_with_index`, explained in P-822 and P-812; made again, both pass); full `goldenProdTest` 1242 passed, 0 failed, 15 skipped (export and library cases); `:compiler:backend:test` 53, `:compiler:driver:test` 345 (2 skipped) and `:compiler:frontend-bridge:test` 98, 0 failed; `:stdlib:checkStdlib` passed; in `rt` `gofmt`, `go vet` and `go test ./...`. Not run: `e2eTest`, `launcherCheck`, the sample projects, a benchmark. The docs-site text is in the report. Probes compared with JVM Kotlin 2.5.0, normal and `--prod`: about 80 lines of output.
