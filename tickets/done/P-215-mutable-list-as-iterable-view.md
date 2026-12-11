# P-215 · A `MutableList` given as an `Iterable` does not see a later `add` (found in P-214)

| Field | Value |
|---|---|
| Stage / WP | compiler (collections, ADR-0004 / ADR-0021 follow-up), found in P-214 (Q561) |
| Depends on | — |
| Route | major |
| Spec | ADR-0021, `IrToGo.exprAs` (the `rt.SliceIterable` conversion), `rt/iterator.go` (`SliceIterable`), docs/dialect.md (Iterable as a type) |

## Goal
A `MutableList` given where an `Iterable` is expected stays a view of the list, as in Kotlin (the same object), so an element added later is seen.

## Scope
- in: `val ml = mutableListOf(1, 2, 3); val asIt: Iterable<Int> = ml; ml.add(4); println(asIt.count()); println(asIt.toList())` prints `3` and `[1, 2, 3]`
  (Kotlin: `4`, `[1, 2, 3, 4]`; verified 2026-12-11): the conversion is `rt.SliceIterable[int](*ml)`, a copy of the slice header, so the `append` of `ml.add`
  is not seen (a `set` of an existing index is). docs/dialect.md calls the wrapper "a view, no copy". Probably an rt view over the `*[]T` box
  (`rt.PtrIterable[T](ml)`, whose `Iterator()` reads `*p` when it is asked), or a diagnostic until then. The same for a `MutableList` in a function-type
  adapter (`() -> MutableList<Sq>` as `() -> Iterable<Shape>`) and a tuple component.
- out: P-214 (the everyday calls on an `Iterable`)

## Deliverables
- `compiler/backend`, `rt/iterator.go`; golden case (output)

## Acceptance criteria
- [x] the form above prints the Kotlin result; a `List` (not mutable) keeps `rt.SliceIterable`
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `rt/iterator.go`: `rt.PtrIterable[T](p *[]T) Iterable[T]`, the view of a `MutableList` through its box: every `HasNext` / `Next` of its iterator reads `*p`,
  so an element added (removed, set) after the conversion is seen, also by an iterator that is already walking the list (`hasNext()` reads the current size, as
  `ArrayList`'s does); nil `p` is nil; `String()` and `viewSource()` give the list, so `rt.Equals` (both orders), `rt.HashCode`, `rt.ToString` are the list's. `Unview` and
  `unOpt` (`rt/equals.go`) now see through a view of a view (`rt.WidenIterable` over `rt.PtrIterable`). `compiler/backend/.../IrToGo.kt`: new `listView` makes
  `rt.PtrIterable[T](g)`, and `rt.WidenIterable[S, T](rt.PtrIterable[T](g))` when the Go element types differ (`Sq` as `Shape`, `Int` as `Int?` / `Any`, a type parameter
  `T` as `Shape`), with the element checks of a list (`listElementProblem`) and a diagnostic for Go struct elements into a named Go empty interface (`structElements`, the
  predicate `listWiden` used, now shared). `iterableOf` (single values: locals, arguments, results, `return`, branch values, a tuple built at the target type, nullable
  `MutableList?`) uses it for every `MutableList` except a fresh list at the conversion and a private local (a bare slice that is only borrowed there, ADR-0004), which have
  no other holder; `listConv` (function-type adapters, results and parameters) uses it for every `MutableList`. `rt.SliceIterable` stays for `List` / `Collection`.
- Golden changes: new `mutable_list_iterable_view` (the ticket's form with `count()` / `toList()` / `println` / template / `==` both orders / `hashCode`; `set`, `removeAt`,
  `clear` seen, iterating twice; an iterator that sees a later `add`; an argument kept by the callee; a function result, a property, a list element; a reassigned variable
  keeping the old list; widened `Sq` as `Shape`, `Int` as `Int?` and `Any`; nullable null and non-null, widened nullable; adapters of results, widened results, nullable
  results, parameters; a tuple component; `MutableList<T>` as `Iterable<Shape>` / `Iterable<T>`; a fresh list and a `List` keeping `rt.SliceIterable`; output by hand from
  Kotlin's semantics); new diagnostic `mutable_list_iterable_view_unsupported` (boxes into `Any?`, single and nullable, tuples, nested `MutableList`s, in function-type results and
  parameters; `.err` from the compiler output, the messages a `List` gets). Updated `.go`: `iterable_values` (`Total(rt.PtrIterable[int](numbers))`),
  `function_collection_adapters` (three `MutableList` adapters / single values; two stale comments in its `.kt`).
- Deviations from ticket/spec (+ ADR link): none. ADR-0021 (Q124 section) gets a P-215 note. A `MutableList` inside an existing tuple of other type arguments
  (`p: Pair<MutableList<Int>, Int>` as `Pair<Iterable<Int>, Int>`) was and stays a diagnostic (Q542); a tuple built at the target type converts its component with the view.
- Findings / open questions added to docs/open-questions.md: Q561 resolved; Q564 (a top-level `var kept: Iterable<Int> = listOf()` is a vet error, ticket P-217).
- Launcher: `gokt/` and `launcher/` contain no `SliceIterable` / `IterableOrNil`, so its generated Go is unchanged; `launcherSync` not run.
- Verification (targeted only, owner rule): `./gradlew goldenTest -Pcase=mutable_list_iterable_view` PASS, `-Pcase=mutable_list_iterable_view_unsupported` PASS; neighbours
  one by one (see the major report for the list), all PASS, `.go` changed only for `iterable_values` and `function_collection_adapters` (updated with `-PupdateGolden -Pcase=`,
  then PASS); `./gradlew :compiler:backend:test` PASS; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean / PASS (new `TestPtrIterableIsAView`,
  `TestPtrIterableIteratorSeesAppend`, `TestPtrIterableNil`, `TestViewOfAView`). Full gate, e2e, launcher and docs site not run / not edited (brief).
