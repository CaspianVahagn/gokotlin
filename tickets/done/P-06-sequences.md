# P-06 · Sequences

| Field | Value |
|---|---|
| Stage / WP | S2.8 (plan) |
| Depends on | R-01 |
| Route | scout |
| Spec | docs/open-questions.md (Q6) |

## Goal
Provide `Sequence<T>` (`sequenceOf`, `asSequence`, lazy operators) on Go iterators.

## Acceptance criteria
- [x] `Sequence<T>` is Go's `iter.Seq[T]` (ADR-0023); `for (x in seq)` is `for x := range seq`
- [x] sources `sequenceOf`, `emptySequence`, `asSequence()` (List, MutableList, Array, Set, Map, Iterable, ranges), `generateSequence` (three forms)
- [x] lazy operators `map`, `mapIndexed`, `mapNotNull`, `filter`, `filterNot`, `filterNotNull`, `onEach`, `take`, `drop`, `takeWhile`, `dropWhile`, `flatMap`, `flatten`, `distinct`, `zip`, `chunked`, `withIndex` (in a `for`), `sorted`, `sortedDescending`, `sortedBy`; terminal operations `toList`, `toSet`, `first`, `firstOrNull`, `count`, `sum`, `sumOf`, `any`, `all`, `none`, `forEach`, `joinToString`, `fold`, `reduce`, `max`, `min`, `find`, `last`, `elementAt` and more; laziness as in Kotlin (golden `sequences_lazy`: interleaving, infinite sequence with `take`)
- [x] `sequence { }` / `iterator { }`: an error at the call (suspend lambdas, P-02), golden `sequences_unsupported`; Q214
- [x] golden cases `sequences_basic`, `sequences_lazy`, `sequences_terminal` (+ `sequences_types`, `sequences_unsupported`); `docs/dialect.md` (Sequences), ADR-0023, Q6 resolved, T17 updated; Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-03
- Summary: `stdlib/src/kotlin/sequences/Sequences.kt` (the `Sequence` class shell, sources, operators, terminal operations, the erroring builders), the identity primitive `gokotlin.internal.seq` (`InternalHelpers.kt`), `rt/seq.go` with `rt/seq_test.go` (the generic lazy operators). Backend: `TypeMapper.sequenceType` (`iter.Seq[T]`, nilable), `iter` in `GoNameRules.IMPORT_QUALIFIERS`, `ForLoopsLowering` (a `Sequence` source is a Go `range`; `withIndex()` of a sequence is `rt.SeqIndexed`), `IrToGo` (`(a..b).asSequence()` reads the range: `rt.SeqRange` / `rt.SeqRangeUntil`). **Decision (ADR-0023):** operators whose element is opaque are generic rt functions (readable one-liners, tested in Go), operators that depend on element semantics (equality, `T?`) and the terminal operations are inline Kotlin over `seq { yield -> }` and plain loops.
- Deviations from ticket/spec (+ ADR link): [ADR-0023](../../docs/adr/0023-sequences.md); T17 of `00-decisions.md` is "in scope since P-06".
- Findings / open questions added to docs/open-questions.md: Q214 (Q6 resolved)
- Verification: `./gradlew check :cli:test e2eTest` green; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` green. Changed existing goldens: none (`iter` is a new reserved qualifier; no case has a local of that name). New goldens: `sequences_basic`, `sequences_lazy`, `sequences_terminal`, `sequences_types`, `sequences_unsupported`.

