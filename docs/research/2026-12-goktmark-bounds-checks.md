# goktmark vs goldmark: bounds checks (P-381 phase 1, 2026-12-17)

Question: do goktmark's generated loops and slice reads carry more bounds checks than goldmark's hand-written Go, and which generated-Go pattern
causes each extra one? Compile-time analysis only (`-d=ssa/check_bce/debug=1`), no benchmark. Input: goktmark `gen/` generated with the master compiler
(c49c1442), goldmark v2.2.0 (`goktmark/reference/goldmark`), Go 1.26.

Result in one paragraph: goktmark has 500 check sites in its own code against goldmark's 391 (+28 %), but the gap is not spread over loops: of the
+109 net sites, **96 are lookup tables that are `[]bool` / `[]int` slices instead of `[256]T` arrays** (26 direct, 70 through inlined `util.IsSpace` /
`IsPunct` / `EscapeHTMLByte` / `Utf8Len`; P-380), 26 are the port's `SegmentList.at(i)` accessor, 7 are slices read through a pointer, 3 `rt.CopyInto`;
slicing (`a[x:y:y]` and `a[x:y]`) has 33 sites fewer than upstream, and plain `b[i]` indexing is the same (209 vs 199). The loop shapes the ticket
suspected (`indices` not becoming `range`, length not hoisted, `ByteArray` nil prologue, `a[x:y:y]`) cost nothing measurable in check count. Phase 2 has
almost no emitter work left outside P-380; see "Ranked list".

## Method

1. Backed up goktmark's `gen/` (ignored by git), regenerated it with `cli/build/install/gokt/bin/gokt-jvm build` (master), copied the result to
   `/tmp/bce-gen-master`, restored the backup afterwards (`diff -r` empty). Go build with a `-modfile` copy of `go.mod` that adds
   `replace github.com/CaspianVahagn/gokotlin/rt => <checkout>/rt` and `GOWORK=off`.
2. `go build -a -gcflags='example.com/goktmark/...=-L -d=ssa/check_bce/debug=1' ./gen/...` and, in `tools/goldmark-ref`,
   `go build -a -o /dev/null -gcflags='github.com/yuin/goldmark/v2/...=-L -d=ssa/check_bce/debug=1' ./...`. `-L` makes the compiler print the Go
   position in brackets next to the `//line` position (Kotlin), so every check has both a Go line and a Kotlin line. Lines are
   `Found IsInBounds` (an index `a[i]`) or `Found IsSliceInBounds` (a slice expression).
3. A small Go tool (`/tmp/bcetool`, not kept: `go/parser` with `PositionFor(pos, false)` to ignore `//line`) maps each check to its enclosing function
   (package-level initialisers are `<init>`). Counts are **unique (Go file, line, column, kind)** sites: an inlined callee reports its checks at the
   call site of each caller, so the raw line count (708 vs 450) is higher than the number of distinct sites. Sites inside inlined stdlib (`slices`)
   and `rt.CopyInto` are listed separately.
4. Each site is classified by the generated line (a regex over the Go source line, hand-checked on the hot functions). A static count is not an execution
   count: a check in `parseBlock`'s byte loop runs millions of times, one in `Open` once per block. The weights below come from the P-368 profile
   (`2026-12-goktmark-cpu-profile.md`), not from this analysis.
5. Micro experiments in `/tmp/bcetest` for what Go can and cannot prove (tables below).

Limits: classification by regex (T1b counts a line that calls an inlined table helper, even when the same line also has a plain `b[i]`; the same regex
is applied to goldmark, 18 sites there, which is why the net is 70, not 88); function names differ between port and upstream (`ContinueBlock` /
`Continue`, `Write_` / `Write`, `scan` / `Scan`), mapped by hand; no execution counts.

## Totals

Unique check sites in the package's own sources (excluding `slices` / `rt` inlined code), by the package of the Go file:

| package | goktmark | goldmark | goktmark IsInBounds / IsSliceInBounds | goldmark IsInBounds / IsSliceInBounds |
|---|--:|--:|--:|--:|
| parser | 211 | 146 | 166 / 45 | 84 / 62 |
| text | 125 | 97 | 80 / 45 | 43 / 54 |
| extension (incl. `extension/ast`) | 85 | 79 | 66 / 19 | 58 / 21 |
| util | 66 | 44 | 38 / 28 | 12 / 32 |
| renderer/html | 20 | 12 | 11 / 9 | 3 / 9 |
| ast | 10 | 6 | 8 / 2 | 5 / 1 |
| renderer | 6 | 7 | 6 / 0 | 7 / 0 |
| cmd/goktmark (main) | 2 | n/a | 0 / 2 | n/a |
| **all** | **525** | **391** | **375 / 150** | **212 / 179** |
| all, without package-level initialisers (`<init>`, `init_`) | 500 | 391 | | |

Raw reported lines (with inlined duplicates): 708 vs 450. Inlined stdlib `slices` sites: 64 vs 32 (sort and `slices.Delete`, `Index`; not in a hot path).
`rt` sites: 7 raw lines, 4 distinct, all `rt.CopyInto` (arrays.go:35-36).

Goktmark has +163 `IsInBounds` and -29 `IsSliceInBounds` against goldmark: the extra checks are indexes, not slices.

## Pattern classification

Whole code base, without initialisers, unique sites, goktmark vs goldmark (T1 / T1b / T4 / T2 / T6 exist only on the goktmark side except T1b):

| id | pattern (generated Go) | goktmark | goldmark | net |
|---|---|--:|--:|--:|
| T1 | lookup table is a slice, indexed by a masked byte: `p.triggerable[int(c)&255]`, `CharFlags[int(c)&255]`, `htmlEscapeTable[..]`, `urlTable`, `emailTable` | 26 | 0 | +26 |
| T1b | the same table lookup inlined from a helper and reported at the caller's line: `util.IsSpace(x)`, `IsPunct`, `EscapeHTMLByte`, `Utf8Len`, `IsBlank` and `TrimLeft/RightSpaceLength` (they call `IsSpace`) | 88 | 18 | +70 |
| T4 | `SegmentList.at(i)`: `if i == 0 { return s.first }; return s.rest[i-1]`, called once per field (`Start`, `Stop`, `Padding`, `ForceNewline`) | 26 | 0 | +26 |
| T2 | slice read through a pointer: `(*openedBlocks)[i]` (a `MutableList` is `*[]T`) | 8 | 1 | +7 |
| T6 | `rt.CopyInto(dst, src, off, from, to)` (two slice expressions inside `rt`) | 3 | 0 | +3 |
| T7 | plain `b[i]`, `line[i]`, `alignments[i]`, ... in the same shape upstream has | 209 | 199 | +10 |
| T3 | 3-index slice `a[x:y:y]`, `a[x:len(a):len(a)]` (how a `ByteArray` sub-range is emitted) | 74 | (in T5) | |
| T5 | 2-index slice `a[x:y]` | 66 | 173 | |
| T3 + T5 | | 140 | 173 | -33 |
| | total | 500 | 391 | +109 |

Excerpts (Go line, Kotlin line):

- T1: `if i == 0 || p.triggerable[int(c)&255] {` (`Parser.kt:1175`), `flags := CharFlags[int(c)&255]` (`Parser.kt:1176`),
  `ips := p.inlineParsers[int(parserChar)&255]` (1184), `if !p.rejectable[int(parserChar)&255] {` (1194). Upstream: `p.triggerable[c]` with
  `triggerable [256]bool`, no check. `return spaceTable[int(c)&255]` (`Util.kt:604`, `IsSpace`), `return htmlEscapeTable[int(b)&255]`
  (`Util.kt:468`). `&255` does not help: Go knows `x & 255 < 256` but not `len(slice) == 256`. With `var tab [256]bool` the same expression has no check
  (experiment E3b below). A slice in a global or struct field is also a header load (pointer and length) per use, which the array does not need; that
  cost is not in these counts.
- T1b: `if i != stop-1 && util.IsSpace(line[i]) {` (`AtxHeading.kt:94`), `for i < len(line) && !util.IsSpace(line[i]) ...` (`Attribute.kt:70`),
  `t.w.Write_(rt.NotNilSlice(util.EscapeHTMLByte(p[i])))` (`Html.kt:848`). Goldmark has the same call shapes; its helpers index `[256]bool` arrays.
- T4: `b.posStart = b.segments.Start(i)` ... `b.posForceNewline = b.segments.ForceNewline(i)` (`Reader.kt:560-563`, 4 sites in `setPos`; upstream
  `s := r.segments[line]`, 1 site). Each accessor reloads `s.rest` after the stores to `b.*`, which Go has to assume can alias. `at` also copies a
  32-byte `Segment` per call.
- T2: `be := (*openedBlocks)[i]` (`Parser.kt:1073`), `thisParent = (*openedBlocks)[i-1].Node` (1098), `lastNode := (*openedBlocks)[lastIndex].Node`
  (1100), `if (*openedBlocks)[lastIndex].Node != lastNode {` (1104). Upstream copies the slice header into a local (`openedBlocks := pc.OpenedBlocks()`,
  `for i := range l`, `openedBlocks[i]`), so Go proves all four. The goktmark loop calls `p.openBlocks(...)` / `closeBlocks(...)` between the length
  test and the index; those can append to or truncate the shared list, so Go (correctly) reloads and re-checks.
- T6: `rt.CopyInto(result, slice, 0, 0, endIndex)` (`Value.kt:583`, `SegmentBytes`), `rt.CopyInto(_t2, bigger, ...)` (`Value.kt:640`, `SegmentList.Add`).
- T3 vs T5: `t.w.Write_(p[n:i:i])` (`Html.kt:845`) against upstream `w.w.Write(p[n:i])`. Same number of reported sites; see E1 (the third index
  adds no second check when Go knows `i <= len(p)`).

### What Go can and cannot prove (micro experiments, `/tmp/bcetest`)

| id | shape | check? |
|---|---|---|
| E1 | `for i := 0; i < len(p); i++ { p[n:i] }` and `p[n:i:i]` | one site each, 2 panic calls each; the 3-index form costs no extra check |
| E1c/d | `p[n:len(p):len(p)]` vs `p[n:]` | 2 vs 2 panic calls |
| E2a | `for i := 0; i < n; i++ { (*l)[i] }` | yes (n unrelated to the length) |
| E2b | `m := len(*l); for i := 0; i < m; i++ { (*l)[i] }` through a pointer, no call in the body | **no check** (same memory state) |
| E2c/d | local copy `s := *l` / slice parameter, `for i := range m` | no check |
| E3a, E3c, E3e | `tabS[int(c)&255]` (global slice), `p.tab[int(c)&255]` (field slice), `tabS[c]` (`uint8`) | check |
| E3b, E3d | `tabA[int(c)&255]` and `tabA[c]` with `var tabA [256]bool` | **no check** |
| E4a/b | `if i >= 1 { rest[i-1] }` | check; with `&& i <= len(rest)` none |
| E5a | `if i < len(b) { b[i] }` for an `int` parameter `i` | check (negative not excluded), same upstream |
| E5c/d | `for i := range b` / `for i := 0; i < len(b); i++ { b[i] }` | none |
| F1 | `_t1 := len(p); for i := 0; i < _t1; i++ { p[i] }` (how `indices` / `until size` is emitted) | **none** |
| F2/F7/F8 | the same with a call in the body (after the index) or a field slice | none |
| F3 | `if p == nil { p = []int8{} }` before the loop (the `ByteArray` parameter prologue) | none |
| F4/F5 | `for i < len(p) { p[i]; i += 2 }` (stride 2, `i` declared `0`) | check (Go cannot show `i` does not overflow) |
| G1/G5 | `i := 0; for i < len(p) { p[i]; i++ }`, `if i < 0 { return }; for i < len(p) { ... }` | none; G2 (`i++` twice), G3, G4 (unknown-sign `i`) check |
| F9, F10, F11 | index bound unrelated to the slice length, `int64` loop variable converted to `int` | check |

## Per hot function

Hot list = the P-368 profile. "Share" is the flat share of goktmark's `_data.md` / README samples (P-368, goldmark's own hot function in brackets
where a name differs). Sites are unique Go positions, goktmark / goldmark, with the class of the extra ones.

| function (goktmark / goldmark) | share | sites | extra sites by class |
|---|--:|--:|---|
| `parserImpl.parseBlock` / `parser.parseBlock` | 8.7 % / 12.7 % | 7 / 3 | T1 x4: `triggerable`, `CharFlags`, `inlineParsers`, `rejectable` (per byte / per trigger byte) |
| `parserImpl.openBlocks` / `openBlocks` | 3.7 % / 3.4 % | 4 / 3 | T1 x1: `blockParsers[int(line[pos])&255]` (per line); the other three are upstream's too |
| `parserImpl.parseBlocks` / `parseBlocks` | 2.0 % / 1.0 % | 6 / 2 | T2 x4: `(*openedBlocks)[..]` (per line and open block) |
| `parserImpl.closeBlocks` / `closeBlocks` | n/a | 2 / 3 | none (T2 x1 replaces a slice site) |
| `ast.walkHelper` / `walkHelper` | 2.3 % / 1.9 % | 0 / 0 | none |
| `textWriter.Write_` / `Write` | 1.4 % | 5 / 3 | T3 x2 instead of T5 x2 (no extra); `positions[k]` x2 (`make([]int, 5)` indexed by `k < len(htmlEscapedBytes)`, upstream `[5]int` with `range`) |
| `textWriter.writeShort` | 2.2 % | 3 / 2 | T1b x1: `EscapeHTMLByte(p[i])` (the table) |
| `commonMarkHTML.renderText` / `renderText` | 1.5 % (goldmark) | 1 / 0 | T1b x1: `util.IsSpace(b[i])` in `for i >= 0 && ...` |
| `util.EscapeHTMLByte` | 1.8 % / 1.7 % | 1 / 0 | T1 x1 (`htmlEscapeTable` slice) |
| `util.IsSpace` | 1.1 % | 1 / 0 | T1 x1 (`spaceTable` slice) |
| `util.IndexByte` (port wrapper) | 0.5 % | 1 / (std `bytes.IndexByte`) | T3 x1: `b[from:len(b):len(b)]`, upstream `p[n:]` has the same site at the caller |
| `readerImpl` `Peek` / `Advance` / `AdvanceLine` / `AdvanceToEOL` | ~1 % each | 1 / 2, 2 / 2, 1 / 1, 1 / 1 | none (`r.source[r.posStart]` has the same check upstream) |
| `blockReaderImpl.Peek` / `Advance` / `AdvanceLine` / `AdvanceToEOL` | ~1 % | 1 / 2, 1 / 1, 1 / 1, 1 / 1 | T4 x1 in `AdvanceLine` (`segments.Start(b.line)`) |
| `blockReaderImpl.setPos` / `SetPosition` | (inlined into Advance*) | 4 / 2 | T4 x4 vs `r.segments[line]` x2 |
| `mergeOrAppendTextSegment` | 4.1 % (README) | 0 / 0 | none (its cost is the type assertions, P-370) |
| `ScanEmail` | 3.1 % (README) | 2 / 1 | T1 x1: `emailTable[int(_t1)&255]` |
| `linkifyParser.Scan` / `scan` | ~1 % | 3 / 6 | none extra (goldmark's is the regexp variant) |
| `tableParagraphTransformer.parseRow` | 1.4 % (README) | 7 / 5 | 2 extra IsInBounds on the `TrimLeftSpace(..).TrimRightSpace(..)` lines (inlined `TrimLeftSpaceLength` -> `IsSpace`; the T1b regex misses them, so they count as T7 above); `alignments[i]` and `line[closure]` as upstream |
| `fencedCodeBlockParser.ContinueBlock` / `Continue` | 2.1 % | 3 / 2 | T1b x1 (`IsBlank` inlines `IsSpace`) |
| `codeSpanParser.Parse` | 1.3 % | 2 / 2 | none |
| `Segment.TrimLeftSpace` / `TrimRightSpace` | (callers) | 2 / 1 each | T1b x1 each (`TrimLeftSpaceLength` -> `IsSpace`) |
| `ParseContext.LastOpenedBlock`, `BaseNodeBase.AppendChild`, `renderFn` | 2.0 %, 2.0 %, 1.5 % | 0 / 0 | none (their cost is `Opt`, `NotNil`, type switches: P-371, P-374) |

About +19 extra static sites in 24 hot functions, 10 of them in the two functions with the per-byte loops (`parseBlock` x4 per byte and `writeShort` /
`EscapeHTMLByte` / `IsSpace` x1 each per byte). Other hot functions (`walkHelper`, `mergeOrAppendTextSegment`, `AppendChild`, `PeekLine`,
`readerImpl`, `codeSpanParser`) have the same checks as upstream or none. The `parseBlock` line `if (i == 0 || triggerable[c.u])` is the one measured
in P-368 (320 ms vs 150 ms of 11 s) and the `[256]bool` experiment there gave -2 to -5 % best-of-12, which is the realistic ceiling for this
note's findings on `_data.md`: bounds checks do not explain the "7 to 10 points spread thin" of P-368; a few percent at most are in T1.

## Candidates the ticket named: confirmed or refuted

| candidate | verdict |
|---|---|
| `for (i in x.indices)` not becoming `for i := range x` | refuted for the check count: emitted as `_t1 := len(x); for i := 0; i < _t1; i++` (F1, no check). Go also proves it with a call in the body (F2, F7). 13 loops in `gen/` have that form. |
| length not hoisted | refuted; hoisted loops are free, un-hoisted `i < len(s.a)` loops are free too until a call sits between the test and the index (E2a vs E2b). |
| slice read through a pointer each iteration (`*p.openedBlocks`, `MutableList` as `*[]T`) | confirmed, but only 8 sites and only where the body calls something that can change the list (`parseBlocks`: 4 sites, each executed per open block per line). A local copy would be unsound in an emitter (the list is shared and mutated). |
| `BooleanArray(256)` tables indexed by a byte | confirmed, and the biggest one: T1 + T1b = 96 net sites, all four per-byte `parseBlock` sites, `EscapeHTMLByte`, `IsSpace`. P-380. |
| index after an `i < b.size` test Go cannot connect (different variable, `int64` vs `int`, conversion) | confirmed in kind (F9, F11, E5a) but no instance in a hot function differs from upstream: upstream's `int` indexes have the same unknown-sign problem (`for k >= 0 && line[k] == ...` is flagged on both sides). |
| `rt` helpers (`rt.view`, `Bytes`) adding checks | refuted for `Bytes` / `NotNilSlice` (conversions, no check); confirmed for `rt.CopyInto` (3 sites, not hot). |
| `ByteArray` parameter prologue | refuted for checks (F3: no check; it costs inline budget and a compare, cause 9 of P-368). |
| 3-index slice `a[x:y:y]` | refuted: same site count as `a[x:y]` (E1), and goktmark has fewer slice sites overall (140 vs 173). |

## Ranked list for phase 2

Weighted by profile share and site count; "P-380" means the fix is the fixed-size array ticket, not a P-381 emitter change.

| rank | change | sites removed | where hot | expected effect | ticket |
|--:|---|--:|---|---|---|
| 1 | `val x = BooleanArray(256)` / `IntArray(256)` (never reassigned, never resized) as `[256]T`, also as a struct field array (`triggerable`, `rejectable`, `charFlags`, `spaceTable`, `punctTable`, `htmlEscapeTable`, `urlTable`, `emailTable`, `blockParsers`/`inlineParsers` as `[256]*[]T`) | 96 (T1 + T1b), plus the slice-header loads | `parseBlock` x4 per byte, `EscapeHTMLByte` / `IsSpace` per text byte, `ScanEmail`, `openBlocks` | 2 to 5 % of `_data.md` (P-368 experiment with `triggerable` alone: -2 to -5 %; the other tables add `EscapeHTMLByte` 1.8 % and `IsSpace` 1.1 % flat, of which the check and header load are a part) | **P-380** |
| 2 | `positions = IntArray(5)` as `[5]int` and `for ((k, c) in table.withIndex())` as `range` | 2 | `textWriter.Write_` (long text only) | negligible; falls out of rank 1 if constant-size `IntArray(n)` locals become arrays | P-380 |
| 3 | SegmentList accessors: read the `Segment` once (`val s = segments[i]; posStart = s.start ...`) or make `setPos` take the segment | 22 of 26 | `blockReader.setPos` / `AdvanceLine` / `SetPosition`, `Lines.Bytes`, `ValueBetween` (blockReader ~1 % flat each) | <= 0.3 % | goktmark port, not a compiler change |
| 4 | `parseBlocks`: snapshot of the list (`val ob = pc.openedBlocks` iterated as a local array) | 4 | per line and open block | < 0.2 % | goktmark port; unsound as an emitter rewrite |
| 5 | `rt.CopyInto` with constant destination offset -> builtin `copy(dst[off:], src[from:to])`, or drop the second slice expression | 3 | `SegmentBytes` (Segment bytes with padding), `SegmentList.Add` (growth) | not measurable | optional, rt |
| 6 | emitter: `for i in 0 until n` with `n = a.size` known as range loop | 0 | n/a | none: Go already proves `_t1 := len(a); i < _t1` (F1) | drop |

Emitter work for the originally planned P-381 phase 2 (range loops, local copy of a field slice in a loop) has no measurable site count to remove:
the loop forms already prove, and the one place a local copy would remove checks (`parseBlocks`) is unsound without alias analysis. What remains is rank 1,
which P-380 already covers, and ranks 3 to 5, which are goktmark source or a tiny `rt` change.

### What is P-380 and what is P-381

- P-380 (fixed-size arrays): T1 and T1b, 96 of the 109 net extra sites, the only pattern with a per-byte weight. Also removes the slice-header load, which
  a check count does not show.
- P-381 proper: T2 (7), T4 (26), T6 (3), none of them hot enough to move a benchmark by 1 %. The check-count regression gate is the one useful artefact:
  `-gcflags='...=-L -d=ssa/check_bce/debug=1'` over `gen/` with the mapping tool, comparing per-function counts. If P-381 stays, make it that gate (a script
  that fails when a hot function gains a check) instead of emitter rewrites.

Recommendation: do not start emitter changes for P-381; fold the ticket into P-380 (phase 2 = verify with this method that the table sites go to 0 and
that `parseBlock` has 3 sites like upstream), file the three port-side items (ranks 3, 4, 5) as goktmark tasks only if the owner wants the last 0.3 %.
The remaining "spread thin" time of P-368 is not bounds checks; the next lead is the instruction count per statement (sign-extending `int(line[i]) ==
int(int8(int('\\')))` compares on `int8` bytes against upstream's `uint8`, interface-typed fields, `Opt` copies), which needs `perf stat` or a disassembly
of `parseBlock` and was out of scope here.

## Reproduce

```bash
cd goktmark && cp -a gen /tmp/bce-gen-backup
mise exec -C <gokotlin> -- bash -c 'cd <goktmark> && <gokotlin>/cli/build/install/gokt/bin/gokt-jvm build'
cp go.mod /tmp/gm.mod; cp go.sum /tmp/gm.sum
echo 'replace github.com/CaspianVahagn/gokotlin/rt => <gokotlin>/rt' >> /tmp/gm.mod
GOWORK=off go build -a -modfile=/tmp/gm.mod -gcflags='example.com/goktmark/...=-L -d=ssa/check_bce/debug=1' ./gen/... 2> gk.txt
(cd tools/goldmark-ref && GOWORK=off go build -a -o /dev/null -gcflags='github.com/yuin/goldmark/v2/...=-L -d=ssa/check_bce/debug=1' ./... 2> ../../gm.txt)
# map "kt:line:col[go:line:col]: Found ..." to the enclosing func with go/parser (PositionFor(pos, false)), dedupe on (go file, line, col, kind)
rm -rf gen && cp -a /tmp/bce-gen-backup gen
```
