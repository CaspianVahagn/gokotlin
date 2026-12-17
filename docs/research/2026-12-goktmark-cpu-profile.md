# goktmark vs goldmark: where the CPU goes (P-368, 2026-12-17)

goktmark v0.11.0-alpha (gokotlin port of goldmark v2.2.0, built with gokotlin v0.11.0-alpha) converts at 0.81x (`_data.md`) and 0.73x
(README `-gfm`) of upstream's MB/s with equal allocations (10828 / 10625 and 5903 / 5937 allocs/op). This note profiles both, attributes the
gap to generated-Go patterns and sorts the causes into compiler / rt and port side.

## Method

- Harness: `goktmark/build/prof/bench_test.go` (goktmark) and the new `goktmark/build/prof/up/bench_test.go` + `go.mod` (upstream, `replace` to
  `reference/goldmark`); `build/` is not tracked. Same inputs, same parser/renderer setup as `scripts/bench.sh` (parser and renderer built once,
  `out.Reset()` + parse + render per op).
- `go test -run xxx -bench <Data|ReadmeGFM> -benchtime 1500x -cpuprofile cpu-<X>.out -o <bin>` for both sides (1500 ops each, so the sample totals are
  comparable: 11.16 s vs 8.70 s on `_data.md`, 7.02 s vs 5.38 s on README `-gfm`). Then `go tool pprof -top`, `-top -cum`, `-list`, `-peek`,
  `-focus`; `go build -gcflags=-m=2` for inlining; `GOGC=off` runs to take GC out.
- The machine was busy (IDE, another agent building, load 2.7 to 5.7): absolute ns are not used, only profile percentages and the code. Wall
  clock in this session: `_data.md` goktmark 6.6 vs upstream 5.1 ms/op, README 4.2 vs 3.2 (same ratio as the idle-machine run).
  With `GOGC=off` the gap is the same (goktmark 3.9 vs 2.9 ms on `_data.md`, 2.3 vs 1.8 on README): it is mutator code, not GC (GC is 8.1 % vs 7.2 %
  of the samples).
- Where the gap sits (`_data.md`, per 1500 ops): parse 6.58 vs 5.39 s (+1.19), render 3.25 vs 2.04 s (+1.21), together 98 % of the difference of
  the totals (2.46 s). Flat time by package with GC off: parser 1.65 vs 1.10 s, `rt` 0.47 s vs 0, runtime/std 1.21 vs 1.07, text 0.65 vs 0.79 (goktmark
  is cheaper there), renderer 0.60 vs 0.57, ast 0.44 vs 0.44.
- Experiments (scratch copies of `gen/` in `/tmp`, goktmark sources untouched): each hand-edit of the generated Go below was benchmarked with 8 to 12 alternated
  runs. Run-to-run noise (+-10 %) is larger than any single cause, so they only confirm the direction; the profile percentages are the numbers.

## Top 20, `_data.md` (flat, 1500 ops)

goldmark v2.2.0:

| # | flat | flat% | cum | cum% | function |
|--:|--:|--:|--:|--:|---|
| 1 | 0.73s | 8.39% | 2.28s | 26.21% | `gm/parser.(*parser).parseBlock` |
| 2 | 0.50s | 5.75% | 0.50s | 5.75% | `indexbytebody` |
| 3 | 0.23s | 2.64% | 0.30s | 3.45% | `gm/ast.(*BaseNode).AppendChild` |
| 4 | 0.22s | 2.53% | 1.91s | 21.95% | `gm/renderer.(*Helper[...]` |
| 5 | 0.21s | 2.41% | 0.21s | 2.41% | `runtime.memclrNoHeapPointers` |
| 6 | 0.20s | 2.30% | 0.30s | 3.45% | `bytes.(*Buffer).Write` |
| 7 | 0.20s | 2.30% | 0.57s | 6.55% | `gm/renderer/html.(*textWriter).writeShort` |
| 8 | 0.20s | 2.30% | 0.20s | 2.30% | `runtime.futex` |
| 9 | 0.19s | 2.18% | 1.30s | 14.94% | `gm/parser.(*parser).openBlocks` |
| 10 | 0.15s | 1.72% | 0.53s | 6.09% | `gm/parser.(*fencedCodeBlockParser).Continue` |
| 11 | 0.15s | 1.72% | 0.15s | 1.72% | `runtime.nextFreeFast` |
| 12 | 0.14s | 1.61% | 0.14s | 1.61% | `gm/text.(*blockReader).Advance` |
| 13 | 0.14s | 1.61% | 0.23s | 2.64% | `gm/text.(*reader).PeekLine` |
| 14 | 0.13s | 1.49% | 0.49s | 5.63% | `gm/renderer/html.(*commonMark).renderText` |
| 15 | 0.13s | 1.49% | 0.13s | 1.49% | `gm/util.EscapeHTMLByte` |
| 16 | 0.12s | 1.38% | 2.04s | 23.45% | `gm/ast.walkHelper` |
| 17 | 0.12s | 1.38% | 3.04s | 34.94% | `gm/parser.(*parser).parseBlocks` |
| 18 | 0.12s | 1.38% | 0.12s | 1.38% | `runtime.memmove` |
| 19 | 0.11s | 1.26% | 1.66s | 19.08% | `gm/renderer.(*nodeRendererFunc[...]` |
| 20 | 0.11s | 1.26% | 0.43s | 4.94% | `gm/text.(*reader).AdvanceLine` |

goktmark:

| # | flat | flat% | cum | cum% | function |
|--:|--:|--:|--:|--:|---|
| 1 | 0.97s | 8.69% | 2.85s | 25.54% | `gk/parser.(*parserImpl).parseBlock` |
| 2 | 0.50s | 4.48% | 0.50s | 4.48% | `indexbytebody` |
| 3 | 0.41s | 3.67% | 1.61s | 14.43% | `gk/parser.(*parserImpl).openBlocks` |
| 4 | 0.26s | 2.33% | 3.25s | 29.12% | `gk/ast.walkHelper` |
| 5 | 0.25s | 2.24% | 0.74s | 6.63% | `gk/renderer/html.(*textWriter).writeShort` |
| 6 | 0.23s | 2.06% | 0.69s | 6.18% | `gk/parser.(*fencedCodeBlockParser).ContinueBlock` |
| 7 | 0.22s | 1.97% | 0.54s | 4.84% | `gk/ast.(*BaseNodeBase).AppendChild` |
| 8 | 0.22s | 1.97% | 0.23s | 2.06% | `gk/parser.(*ParseContext).LastOpenedBlock` |
| 9 | 0.22s | 1.97% | 3.68s | 32.97% | `gk/parser.(*parserImpl).parseBlocks` |
| 10 | 0.20s | 1.79% | 0.20s | 1.79% | `gk/util.EscapeHTMLByte` |
| 11 | 0.18s | 1.61% | 0.18s | 1.61% | `runtime.memmove` |
| 12 | 0.17s | 1.52% | 2.98s | 26.70% | `gk/renderer.(*Helper).renderFn.func1` |
| 13 | 0.17s | 1.52% | 0.18s | 1.61% | `runtime.(*itabTableType).find` |
| 14 | 0.16s | 1.43% | 2.78s | 24.91% | `gk/renderer.NodeRendererFunc.Render` |
| 15 | 0.16s | 1.43% | 1.18s | 10.57% | `gk/renderer/html.(*textWriter).Write_` |
| 16 | 0.15s | 1.34% | 0.26s | 2.33% | `bytes.(*Buffer).Write` |
| 17 | 0.15s | 1.34% | 0.17s | 1.52% | `rt.As[...]` |
| 18 | 0.15s | 1.34% | 0.15s | 1.34% | `rt.Must[...]` |
| 19 | 0.15s | 1.34% | 0.15s | 1.34% | `runtime.futex` |
| 20 | 0.15s | 1.34% | 0.15s | 1.34% | `runtime.memclrNoHeapPointers` |

## Top 20, README -gfm (flat, 1500 ops)

goldmark v2.2.0:

| # | flat | flat% | cum | cum% | function |
|--:|--:|--:|--:|--:|---|
| 1 | 0.54s | 10.04% | 2.33s | 43.31% | `gm/parser.(*parser).parseBlock` |
| 2 | 0.21s | 3.90% | 0.21s | 3.90% | `gm/parser.ScanEmail` |
| 3 | 0.17s | 3.16% | 0.49s | 9.11% | `gm/extension.(*linkifyParser).scan` |
| 4 | 0.16s | 2.97% | 0.20s | 3.72% | `gm/ast.(*BaseNode).AppendChild` |
| 5 | 0.15s | 2.79% | 0.15s | 2.79% | `indexbytebody` |
| 6 | 0.13s | 2.42% | 0.51s | 9.48% | `gm/parser.(*parser).openBlocks` |
| 7 | 0.12s | 2.23% | 0.25s | 4.65% | `gm/parser.(*codeSpanParser).Parse` |
| 8 | 0.12s | 2.23% | 1.06s | 19.70% | `gm/renderer.(*Helper[...]` |
| 9 | 0.11s | 2.04% | 0.11s | 2.04% | `gm/parser.(*parseContext).IsInLinkLabel` |
| 10 | 0.11s | 2.04% | 0.34s | 6.32% | `gm/parser.mergeOrAppendTextSegment` |
| 11 | 0.10s | 1.86% | 1.16s | 21.56% | `gm/ast.walkHelper` |
| 12 | 0.10s | 1.86% | 0.72s | 13.38% | `gm/extension.(*linkifyParser).Parse` |
| 13 | 0.10s | 1.86% | 1.26s | 23.42% | `gm/parser.(*parser).parseBlocks` |
| 14 | 0.10s | 1.86% | 0.16s | 2.97% | `gm/renderer/html.(*textWriter).writeShort` |
| 15 | 0.10s | 1.86% | 0.10s | 1.86% | `gm/text.(*blockReader).Advance` |
| 16 | 0.08s | 1.49% | 0.08s | 1.49% | `gm/text.Segment.Bytes` |
| 17 | 0.08s | 1.49% | 0.37s | 6.88% | `runtime.mallocgcSmallScanNoHeader` |
| 18 | 0.08s | 1.49% | 0.13s | 2.42% | `runtime.tryDeferToSpanScan` |
| 19 | 0.07s | 1.30% | 0.07s | 1.30% | `runtime.memclrNoHeapPointers` |
| 20 | 0.06s | 1.12% | 0.11s | 2.04% | `gm/parser.(*fencedCodeBlockParser).Continue` |

goktmark:

| # | flat | flat% | cum | cum% | function |
|--:|--:|--:|--:|--:|---|
| 1 | 0.89s | 12.68% | 3.17s | 45.16% | `gk/parser.(*parserImpl).parseBlock` |
| 2 | 0.29s | 4.13% | 0.70s | 9.97% | `gk/parser.mergeOrAppendTextSegment` |
| 3 | 0.24s | 3.42% | 0.81s | 11.54% | `gk/parser.(*parserImpl).openBlocks` |
| 4 | 0.22s | 3.13% | 0.22s | 3.13% | `gk/parser.ScanEmail` |
| 5 | 0.20s | 2.85% | 0.20s | 2.85% | `indexbytebody` |
| 6 | 0.17s | 2.42% | 1.28s | 18.23% | `gk/renderer.(*Helper).renderFn.func1` |
| 7 | 0.14s | 1.99% | 0.17s | 2.42% | `runtime.(*itabTableType).find` |
| 8 | 0.13s | 1.85% | 1.41s | 20.09% | `gk/ast.walkHelper` |
| 9 | 0.13s | 1.85% | 0.24s | 3.42% | `runtime.tryDeferToSpanScan` |
| 10 | 0.12s | 1.71% | 0.12s | 1.71% | `gk/util.EscapeHTMLByte` |
| 11 | 0.11s | 1.57% | 0.11s | 1.57% | `gk/text.(*blockReaderImpl).Advance` |
| 12 | 0.10s | 1.42% | 0.22s | 3.13% | `gk/ast.(*BaseNodeBase).AppendChild` |
| 13 | 0.10s | 1.42% | 0.17s | 2.42% | `gk/extension.(*tableParagraphTransformer).parseRow` |
| 14 | 0.10s | 1.42% | 0.17s | 2.42% | `gk/text.(*blockReaderImpl).PeekLine` |
| 15 | 0.09s | 1.28% | 0.29s | 4.13% | `gk/parser.(*codeSpanParser).Parse` |
| 16 | 0.09s | 1.28% | 0.09s | 1.28% | `rt.Must[...]` |
| 17 | 0.08s | 1.14% | 0.34s | 4.84% | `gk/extension.(*linkifyParser).Scan` |
| 18 | 0.08s | 1.14% | 0.08s | 1.14% | `gk/util.IsSpace` |
| 19 | 0.08s | 1.14% | 0.08s | 1.14% | `runtime.memmove` |
| 20 | 0.07s | 1% | 1.65s | 23.50% | `gk/parser.(*parserImpl).parseBlocks` |

(`gm/` = `github.com/yuin/goldmark/v2/`, `gk/` = `example.com/goktmark/gen/goktmark/`, `rt.` = `github.com/CaspianVahagn/gokotlin/rt`.) The cumulative
view shows the same two hot paths: `parseBlock` (26 % upstream, 25.5 % goktmark on `_data.md`; 43 % / 45 % on README), and `Walk` + render (23 % / 29 %).

## Causes in the generated Go

Percentages are shares of goktmark's samples (`pprof -focus`), the first for `_data.md`, the second for README `-gfm`. "Cum" counts everything under
the helper; "removable" is the overhead that the wished Go does not have (what upstream also does is subtracted).

| # | Cause (generated-Go pattern) | cum | removable | Fix side | Ticket |
|---|---|---|---|---|---|
| 1 | `rt.As` / `Is` / `AsOrNil` are generic, not inlinable (cost 306 / 81 / 81, budget 80) and assert through the dictionary: `runtime.assertE2I2` -> `getitab` -> `itabTableType.find` instead of the per-site `typeAssert` cache; a failed `is` runs a second `x.([]byte)` assertion. 65 + 37 + 18 sites. Hot: `parseBlock`, `openBlocks`, `fencedCodeBlockParser.ContinueBlock`, `ContextTextWriter`, `Rejects` | 4.5 / 5.0 % (+ `getitab` / `typeAssert` 2.5 / 4.3 %) | 3 to 4 % / 3.5 to 4.5 % | compiler + rt | P-369 |
| 2 | Smart cast in an `if` ... `else` is `rt.Is[*T](x) && x.(*T).f && x.(*T).g()`: four assertions instead of one (`mergeOrAppendTextSegment`: 6.1 % vs upstream's 5.8 % on `_data.md`, 10.0 % vs 6.3 % on README; the line `last.value = last.value.withStop(..)` is 2.9 % vs 0.6 % of the README samples) | 6.1 / 10.0 % | 1.5 / 3 % | compiler | P-370 |
| 3 | `x!!` of an interface: `rt.NotNil[T]` converts to `any` twice, `unOpt` type switch, `reflect.ValueOf` (cost 185). 85 % of it is `BaseNodeBase.appendChild` (`val l = last!!`) | 3.0 / 2.3 % | 2.5 / 2 % | compiler + rt | P-371 |
| 4 | `rt.Must(b.b.Write(p))` (`bytesBufferWriter.write`, 30 sites): cost 86, not inlined | 1.3 / 1.3 % | 1 / 1 % | rt | P-372 |
| 5 | The `io.Writer.Write` bridge of the Kotlin `textWriter` (`rt.TryImpl` closure + `defer caughtGo` + `recover`): every text and code byte goes through it (`Lines.WriteTo`, `SingleLineValue.WriteTo`, `DefaultDecoder.decodeTo` call `Writer.write`). `TryImpl` cum 11.7 % is mostly the `Write_` body that upstream also runs; the wrapper itself (TryImpl 0.7, caughtGo + gorecover 0.8, closure 0.2, Write 0.3) | 11.7 / 5.1 % | 2 / 1 % (half with a closure-free bridge) | compiler + rt | P-373 |
| 6 | `ParseContext.lastOpenedBlock(): Block?` returns `rt.Opt[Block]` (40 bytes) and callers `IsNull()` + `Value()` (32-byte copies); upstream returns the zero `Block` | 2.1 / 0.9 % | 1 to 1.5 % / 0.5 % | compiler (value class results), or port | P-374 |
| 7 | Lookup tables are slices (`BooleanArray(256)` `triggerable`, `charFlags`, `htmlEscapeTable: [][]int8`, `inlineParsers`): a bounds check and a slice-header load per use where upstream has `[256]bool`; `parseBlock` line `if (i == 0 \|\| triggerable[c.u])` 320 ms vs 150 ms | about 1.5 to 2 % / 0.5 % | same | owner decision (language: fixed-size arrays), or port | none |
| 8 | `util.indexByte(b, from, c)` wrapper around `bytes.IndexByte(b.view(from), c)` is not inlinable (cost 115) and called in the long-text path of `textWriter.write` (upstream calls `bytes.IndexByte` directly) | call overhead 0.5 % of the 5.8 % cum | 0.5 / 0.2 % | port | none |
| 9 | Non-null `ByteArray` parameters start with `if p == nil { p = []int8{} }` (`textWriter.Write_`, `renderText`, ...): inline budget and a compare | not measurable here | unknown | compiler | none (not quantified) |
| 10 | goktmark's own `Rejects` pre-scan (linkify): `allReject` 9.1 % of README, but it replaces work of `linkifyParser.Parse` (parse + `allReject` = 1.22 s vs upstream's `Parse` alone 1.20 s per 1500 ops): neutral | 9.1 % (README) | 0 | port, no action | none |

Sum of the compiler / rt causes 1 to 6: about 11 to 13 % of goktmark's CPU on both inputs, of the 19 % (`_data.md`) and 27 % (README) that
goktmark is slower, i.e. roughly half of the gap on `_data.md`. Scratch experiment "all": generated Go with `rt.As` replaced by `x.(T)`
(54 sites), `NotNil` reduced to a nil compare, `mergeOrAppendTextSegment` with one assertion and `textWriter.Write` without the bridge: mean -11 %
(`_data.md`) and -13 % (README) against the unmodified copy, best-of-12 -4 % and -17 % (noisy; consistent with the profile). A `[256]bool` `triggerable`
alone: best-of-12 -2 to -5 % / -2.5 %.

What the profile does not explain (about 7 to 10 points on `_data.md`, more on README): spread thin over `parseBlock`, `openBlocks`, `walkHelper`,
`renderFn` (each 20 to 30 % more flat time than upstream's equivalent for the same lines: more instructions per statement, e.g. `ArrayList` as `*[]T`
(an extra indirection, `*p.openedBlocks`), interface-typed fields where upstream has the same, `Segment` copies). No single function or pattern
accounts for it; the next step is a counter-based comparison (`perf stat` instructions / cache misses, not available on this machine) or disassembly of
`parseBlock`.

## Port-side suggestions (goktmark Kotlin, not tickets)

1. `util.indexByte(b, from, c)` (`util/Bytes.kt`): call `go.bytes.indexByte(b.view(from), c)` at the two uses in `textWriter.write` (as upstream), or give the wrapper a body that
   is inlinable (cost 115 now). 0.5 %.
2. `ParseContext.lastOpenedBlock()` / `Context.lastOpenedBlock()`: return a non-null `Block` with a null-object `Block(EMPTY_NODE, ...)` or `Block?` with a
   sentinel check at the three callers (upstream returns the zero `Block` and tests `.Node != nil`): 1 to 1.5 % until P-374.
3. `triggerable`, `charFlags`, `htmlEscapeTable`: nothing in Kotlin gives a Go array; mask the index only where the table is 256 long (it is already `& 255`),
   or keep a `ByteArray` and read once into a local per line (the loop re-reads the slice header from `p` each iteration in `parseBlock`). 1 to 2 %.
4. Cache `contextTextWriter(rc)` per `renderText`/`renderCodeBlock` call chain only if the renderer keeps it (it does a `Context.get` + `as? BufWriter` per text node; upstream
   the same, so this is about the cost of cause 1, not a port bug).
5. `Rejects` (linkify, cause 10): keep.

## Owner decisions

- Fixed-size arrays (cause 7): a `BooleanArray(256)` that is a `val` property or top-level value, never reassigned and never resized, could be lowered to `[256]bool` (an
  array in the struct, indexable without bounds check by `& 255`). It touches the ByteArray/slice model (ADR-0055 value rules) and the `Arrays` APIs; not ticketed.
- Skip the `Write` bridge for a member that cannot throw (cause 5): needs a throws analysis; P-373 keeps the bridge and makes it cheap.

## Reproduce

```bash
cd goktmark/build/prof
go test -run xxx -bench Data -benchtime 1500x -cpuprofile cpu-Data.out -o gk.test
(cd up && go test -run xxx -bench Data -benchtime 1500x -cpuprofile cpu-Data.out -o up.test)
go tool pprof -top -cum gk.test cpu-Data.out
go build -gcflags=-m=2 ../../gen/goktmark/util 2>&1 | grep "cannot inline"
```
