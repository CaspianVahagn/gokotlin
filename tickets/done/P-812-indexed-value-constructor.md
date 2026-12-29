# P-812 · `IndexedValue(3, "a")` does not compile

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-808 |
| Route | major |
| Spec | docs/dialect.md (`withIndex`) |

## Goal
`IndexedValue(3, "a")` is valid Kotlin: a data class of the stdlib with `index` and `value`. Today: "Too many arguments for 'constructor<out T>(): IndexedValue<T>'".

## Scope
- in: the constructor, `toString`, `equals`, `hashCode`, destructuring, a value that is stored or passed on (`xs.withIndex().toList()`, `first()`)
- in: `withIndex()` in a loop keeps its form without an allocation per element (P-808)
- in: if the costs speak against it, a message with a way out (`Pair`, a data class of the program) instead

## Acceptance criteria
- [x] Same output as the JVM, normal and `--prod`, or the message
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-806 (2026-12-29).

## Completion note

- Date: 2026-12-29
- Summary: `IndexedValue(3, "a")` is the struct value `rt.IndexedValue[string]{Index: 3, Value: "a"}`, the form that `withIndex()` always had, so nothing changes for a loop.
  - Stdlib: a public constructor (an intrinsic, as that of `Pair`), `toString()` and the extension `copy(index, value)`.
  - `rt/tuples.go`: `IndexedValue` has `Equals` and `HashCode` of a data class; `Widen` converts it to a wider type argument, also in its box.
  - Codegen: `==` of two (`rt.Equals`), a `null` among them too; `entryWidens`, which knew `Map.Entry`, covers it, so one is converted wherever a wider type is expected, in a list and an `Iterable` as well. A call of the constructor is made of the wider type at once (`rt.IndexedValue[Shape]{...}`), as a `Pair` is.
  - `SmartCastReads`: a variable of the type `IndexedValue<Any>` that Kotlin reads as an `IndexedValue<String>` after an assignment.
- **Silently wrong before** and fixed by it: two lists of `withIndex()` pairs with data class values were unequal (identity of the values), `hashCode()` of such a list was no Kotlin number, and a null list in a pair printed `[]`. Also a panic: `listOf(Square(1)).withIndex()` given to an `Iterable<IndexedValue<Shape>>`.
- Allocation: none for a value that stays an `IndexedValue`. One for an `IndexedValue<T>?` (a box) and in an `Any`, as before. No measurement: the Go of the existing loops is unchanged (no loop over `withIndex()` changed in a golden).
- Still reported: an `IndexedValue` as a key (`toSet()`, `distinct()`, a map key), `===`, `is IndexedValue<*>` and `as IndexedValue<T>` of an `Any`, and one of a list where one of a list of a wider type is expected; the message names the way out.
- Goldens: new `indexed_value` (output from JVM Kotlin 2.5.0), `indexed_value_unsupported`. Changed: `sequence_with_index.go`, `b.toString()` is `b.String()` (was `rt.ToString(b)`).
- Deviations: none.
- Verification: full `goldenTest`, for P-812, P-821 and P-822 together: 1255 passed, 2 failed (the goldens `nullable_range` and `sequence_with_index`, explained in P-822 and P-812; made again, both pass); full `goldenProdTest` 1242 passed, 0 failed, 15 skipped (export and library cases); `:compiler:backend:test` 53, `:compiler:driver:test` 345 (2 skipped) and `:compiler:frontend-bridge:test` 98, 0 failed; `:stdlib:checkStdlib` passed; in `rt` `gofmt`, `go vet` and `go test ./...`. Not run: `e2eTest`, `launcherCheck`, the sample projects, a benchmark. The docs-site text is in the report. Probes compared with JVM Kotlin 2.5.0, normal and `--prod`: about 190 lines of output.
