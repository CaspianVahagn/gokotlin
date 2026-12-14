# P-312 · `ByteArray.view(from, to)` and `decodeToString(from, to)`: byte ranges without a copy

| Field | Value |
|---|---|
| Stage / WP | post-POC (gokt-1brc finding 1) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md#interop-intrinsics-s5-05 (Bytes, P-166), ADR-0053 |

## Goal
Name a range of a `ByteArray` without copying it: a shared-memory view for Go calls and a decode of a range for map keys. gokt-1brc (port of benhoyt/go-1brc) needed both.

## Scope
- in: `ByteArray.view(fromIndex, toIndex)`, `view(fromIndex)` (Go `b[a:c:c]`); `ByteArray.decodeToString(startIndex, endIndex)`, `decodeToString(startIndex)` (Go `string(b[a:c])`); golden case; dialect.md; ADR-0053.
- out: views of the other arrays (ADR-0053 #5); `binary.NativeEndian` methods (Q774); the other findings of the port (Q773..Q779).

## Deliverables
- `stdlib/src/kotlin/Array.kt`: the four intrinsics
- `tests/golden/bytearray_view` (new)
- `docs/adr/0053-bytearray-view.md` (new), `docs/dialect.md`, docs site `interop/` page on bytes

## Acceptance criteria
- [x] `m[b.decodeToString(a, c)]` of a map of class values is `m[string(rt.Bytes(b[a:c]))]` (no temporary, Go's allocation-free map read)
- [x] a write through a view is seen by the array and the other way round; `r.read(buf.view(n))` fills the array in place
- [x] a Go `append` to a view does not write into the array behind it (three-index slice)
- [x] a receiver or bound with an effect is evaluated once (`next(b).view(8)`)
- [x] `./gradlew goldenTest` green; gofmt / go vet clean
- [x] gokt-1brc r3..r10 rewritten with them, output identical to the Go reference, benchmark rerun

## Notes
Benchmark before (100M rows, best of 5): r3..r6 3.5x..4.3x of Go, r7..r10 1.3x..1.5x. See ADR-0053.

## Completion note
- Date: 2026-12-14
- Summary: four `@GoIntrinsic` declarations in `stdlib/src/kotlin/Array.kt` (no compiler change, no `rt` change: the template language already writes slice expressions, and the repeated `$0` / `$2` get temporaries from the existing argument handling). Golden `bytearray_view` covers the map read, `decodeToString` with and without an end, the shared memory both ways, a Go read into `view(from)`, `bytes.Equal` and `binary.Uvarint` on views, the capacity cut against `strconv.AppendInt`, and the single evaluation of an effectful receiver.
- Deviations from ticket/spec (+ ADR link): new dialect API, [ADR-0053](../../docs/adr/0053-bytearray-view.md). `throwOnInvalidSequence` of Kotlin's `decodeToString` is not offered (ADR-0053 #1).
- Findings / open questions added to docs/open-questions.md: Q773..Q779 (the other gokt-1brc findings).
- Verification: `./gradlew goldenTest -Pcase=bytearray_view` PASS; full gate `./gradlew check :stdlib:checkStdlib` green (536 golden + debug cases, 9 interop cases); docs site example `interop/calling-go/byteRanges` run (`2 true`), `pnpm run publish` done (not pushed to gh-pages); gokt-1brc built with `GOKT_JVM_HOME=cli/build/install/gokt`, all 10 revisions byte-identical to the Go reference r1, `gokt test` green, benchmark in `../gokotlin/gokt-1brc/results/benchall-100m.txt`.
