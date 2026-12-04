# P-80 · Go iterators: `iter.Seq` / `iter.Seq2` as Kotlin `Sequence` (from P-26)

| Field | Value |
|---|---|
| Stage / WP | S5 (plan), post-POC; split from P-26 on 2026-12-04 |
| Depends on | P-26 |
| Route | research → scout |
| Spec | docs/open-questions.md Q157; docs/adr/0025 (amendment of P-26) |

## Goal
`slices.values(list)`, `slices.collect(seq)`, `maps.keys(m)`, `slices.sorted(seq)` and the other functions that take or return an `iter.Seq[V]` / `iter.Seq2[K, V]` can be called from gokotlin.

## Scope
- in: decide and build the conversion between the Go function value `func(yield func(V) bool)` and Kotlin's `Sequence<V>` (a result is a `Sequence` that pulls through `iter.Pull` or a `rt` adapter; a parameter is a Go function that drives a Kotlin iterator); the stub token for a named generic function type (`Seq<V>` is an external class with `invoke` today, and every function with it is `!` in `params` / `returns`); a golden per direction
- out: the type-set and struct-argument work of P-26 (done)

## Acceptance criteria
- [x] `go_iter_seq` golden: a Go iterator consumed by a Kotlin `for` loop and a Kotlin `Sequence` passed to `slices.collect`
- [x] `go_unsupported` still has a diagnostic (it uses `slices.values` as the example today: change it to another unsupported call)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
P-26 decided to leave `iter.Seq` an external class with `invoke` and to report the calls (ADR-0025 amendment). Stop-early semantics (`yield` returns false) and panics inside the iterator are the design questions.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-04
- Summary: no `iter.Pull` or goroutine is needed: a Kotlin `Sequence<T>` already is Go's `iter.Seq[T]` (ADR-0023). The stub generator (`stubgen/TypeMapper.named` / `conv`) writes `iter.Seq[V]` as `Sequence<V>` (token `""`, identity) and `iter.Seq2[K, V]` as `Sequence<Pair<K, V>>` (token `seq2`, only when the element types need no conversion, else `!`); `PackageStub` no longer declares the classes `go.iter.Seq` / `Seq2`; `GoCalls` converts the token with `rt.Seq2ToPairs` (result) and `rt.PairsToSeq2` (parameter), new in `rt/seq.go` with table-driven tests (early stop, empty, round trip, nil, panic passes through; `go test -race`). `DATA_REVISION` 5 -> 6 (stub text changes). Golden `go_iter_seq` (for loop and `break` over `slices.values`, `filter` on a Go iterator, `slices.collect` / `sorted` of a Kotlin sequence, `slices.all` destructured, `maps.collect` of pairs, `maps.keys`). `go_unsupported` (its only case was `slices.values`) is removed: `go_unsupported_pointer` keeps a diagnostic golden. `docs/dialect.md` (Go iterators), ADR-0025 amendment.
- Deviations from ticket/spec (+ ADR link): the ticket expected `iter.Pull` or an rt adapter with a leak risk; none is needed, so no goroutine can leak (only a user's own `iter.pull(seq)` needs `stop()`, documented). `go_unsupported` dropped rather than changed (redundant with `go_unsupported_pointer`). ADR-0025 amended, no new ADR.
- Findings / open questions added to docs/open-questions.md: Q418 (iterators of elements that need a conversion stay reported).
- Verification (2026-12-04): `./gradlew build` PASS; `goldenTest -Pcase=go_iter_seq` PASS; `ideStubs` ok; `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` PASS; `interopTest` 9/9 PASS; `check e2eTest`: see the scout report.
