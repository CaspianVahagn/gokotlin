# P-338 · Allocations, leak patterns and Go smells in generated Go (static part)

Date 2026-12-17 (static part), 2026-12-19 (idle-machine part, section "Idle-machine results"). Status: both parts done; the ohmyGO audit is not run (owner, 2026-12-17: won't fix, the smell scan covers its rules). Nothing in
this note was measured at run time; every number is a compile-time fact from `go build -gcflags=-m=2` or a source count.

## Method

| Step | What | Tool |
|---|---|---|
| Inputs | goktmark `gen/` (2026-12-16, rt v0.10.1-alpha from the module cache), gokt-realword `gen/` (2026-12-15, rt v0.9.0-alpha: older than P-331, so its `rt.NotNil` / `Pair` numbers are pre-P-331), genki `gen/` (**stale**: 2026-12-14, its sources changed since; counts are indicative only), the 490 golden cases that build alone | existing `gen/` trees, not regenerated (no compiler run: the machine is busy) |
| Escape analysis | `go build -gcflags=-m=2 ./gen/...` in each module, golden cases in a temp module (`replace rt => ./rt`) | `scripts/gen-escape-report.sh` (new) |
| Mapping | the generated Go carries `//line`, so the Go compiler already prints the Kotlin `file:line:col`. `-m=2` adds "inlining call to rt.X" at the same position, which names the rt helper behind a site, and "... escapes to heap in F:" which names the enclosing function (package initialisers show as `init`) | the same script |
| Grouping | by message shape + inlined rt helper, see the script header. Sites are de-duplicated; Kotlin test sources are left out (`--tests` adds them: goktmark 1424 -> 1465) | |
| Smells | `scripts/gen-smell-scan.go` (new, `go/ast` only, rules named after ohmyGO's): DEFER_IN_LOOP, BLANK_ASSIGN, CTX_BACKGROUND, GO_STMT, PANIC, LOOPVAR_CAPTURE, ANY_TYPE | `go run scripts/gen-smell-scan.go [-sites] <dir>` |
| Leaks | read of `rt/` for goroutines, global maps, retained slices; grep of the gen trees and goldens | by hand |

Columns of the report: **gen** = escape sites at a Kotlin position; **rt-copy** = escapes inside an rt function body that Go re-analyses in the
generated package (what a helper allocates, not how often; not additive to gen); **in-init** = gen sites inside package initialisers (run once).
"moved" counts `moved to heap` locals. A site is one expression that Go allocates when it runs, so a site in a loop is many allocations and a site
in an initialiser is one.

## Result: escape sites per construct

Gen sites, test sources left out. Goldens are 490 small programs that mostly `println`, so their `interface conversion` row is `fmt.Println(x)`
and is noise; they show which constructs exist, not what costs.

| Construct | goktmark | realworld | genki (stale) | goldens | Compiler cause | Verdict |
|---|---:|---:|---:|---:|---|---|
| Kotlin class / data class instance `&T{...}` | 612 | 123 | 781 | 2391 | every class is a pointer to a Go struct (ADR-0055: value classes with several fields are structs since P-347; ordinary classes are not) | intended; the real cost of goktmark's 1.8x allocs/op. Struct values for non-escaping classes = P-332 / ADR-0055 follow-ups, no new ticket |
| `slice / map / append` | 403 (27 init) | 105 | 468 | 2284 | list / map literals, `mutableListOf`, `ByteArray(n)`, `append` growth; 84 of goktmark's are plain `append` of user code | intended, same as hand-written Go |
| closure (`func literal`) | 104 | 71 | 159 | 423 | real function values (goktmark: `Option { c -> ... }` fun-interface lambdas stored in option lists, registration). Inline-able lambdas leave no func literal at all (the lowering inlines them): no site of this kind comes from an inline-able lambda | intended |
| string concat / conversion | 92 | 18 | 444 | 3029 | string templates, `"index $i out of range"`, `string(bytes)` of `decodeToString` | intended; goktmark's are exception messages (cold) |
| `([]byte)(s)` of `encodeToByteArray` / `toByteArray` | 78 (34 init) | 4 | 18 | 125 | `rt.EncodeToByteArray` is a copy by definition (a ByteArray is mutable) | intended; the 44 of goktmark's outside initialisers that I sampled are option setters and constructors (`Footnote.kt:270`, `Markdown.kt:181`), not the parse / render loop |
| interface conversion (value -> any) | 44 | 93 | 390 | 5934 | variadic `...any` of Go calls (`db.Exec(q, id, ...)`, `fmt`), `rt.AnyOrNil` (`T?` to `Any`) | inherent to the Go API; `AnyOrNil` is Kotlin's `Any` contract |
| `rt.Pair` / `rt.Triple` | 26 | 2 | 45 | 208 | `Pair(a, b)` returned from a **non-inline** function: 24 of 33 goktmark sites escape (`BlockParser.open`, `Footnote`, `DefinitionList`) | **already ticketed: P-349** (ADR-0055 phase 3, Go multiple results). Inline-function Pairs are gone since P-331 |
| `*T` box of `T?` (`rt.Ptr`) | 21 | 8 | 148 | 756 | `Int?` / `String?` are `*T`. goktmark: 14 of the 21 are `rt.Ptr("message")` in `throw IndexOutOfBoundsException("...")`, the others are `String?` results (`languageBytes(source)?.let { ... }`); 208 `rt.Ptr` uses in all, 46 inlined sites, 27 escape | cold path in goktmark -> won't fix. genki's 148 (ids as `Long?`) not looked at site by site |
| `rt.Str` (`"$x"` of a nullable) | 0 | 0 | 37 | 1172 | `Str[T](p *T)` is `fmt.Sprint(*p)`: boxes the value into an interface (one allocation, two for a `String?`); `StrDouble` / `StrFloat` / `StrChar` already avoid it | **fixable: P-356** |
| `rt.Widen*` | 0 | 0 | 0 | 151 | `Iterable<Sub>` as `Iterable<Super>` allocates `widenedIterable` / `widenedIterator` wrappers (94 in one golden); `WidenList` copies | variance needs it; won't fix, document in the cost list of `docs/dialect.md` if a user asks |
| `rt.Opt` boxing | 0 | 0 | 0 | 25 | boundary to Go APIs with `Opt` | intended |
| `rt.NotNil` / `NonNil` | **0 of 118 uses escape** | 0 | 0 of the uses | 1 | P-331 made the helpers allocation-free | the P-331 result holds |
| local moved to heap | 10 | 68 | 154 | 159 | `&id` given to `rows.Scan(&id, ...)` (realworld: 64 of 68 are `var x` of `sqlite/Queries.kt` given to `Scan`), variables captured by closures | inherent to Go (`Scan` takes `any`) |
| zero-size `context.backgroundCtx{}` to interface | 0 | 44 | 101 | 97 | `context.Background()` converted to `Context` | no allocation (zero-size); noise in `-m`, the script reports it apart |
| `StructOf` / `As` / `Lookup` boxes | 6 | 0 | 0 | 8 | `x is bytes.Buffer` on a Go struct copies the struct when the interface holds a value | per `convert`-call, not per byte; won't fix |
| exception construction | 13 | 4 | 21 | 379 | `NewXException(...)` | cold path |
| `[]any{...}` spread | 2 | 0 | 0 | 8 | `vararg` to `...any` | inherent |
| other | 0 | 0 | 1 | 603 | goldens: constants and index expressions printed | noise |
| **total gen sites** | **1424** | **541** | **2768** | **17756** | | |
| rt-copy (inlined rt bodies) | 52 | 28 | 41 | 674 | `Pair.String`, `As`, `Ptr`, `Lookup` instantiated in the package | informative only |

Where goktmark allocates in the hot path (by `-m=2` function): `Config.Copy`, `NewConfig`, `newParserImpl`, `NewParser`, `NewRenderer` are
set-up code; per-conversion sites are `findSubMatchReader`, `codeSpanParser.Parse`, `rawHTMLParser.parseComment`,
`parseLinkReferenceDefinition`: nearly all are `&ast.Node{}` / `&text.Segment{}` / `&text.SingleLineValue{}` / `&text.SavedPosition{}` /
`&text.Index{}` (classes that goldmark has as values) and the `Pair` of non-inline results. That matches the measured 1.8x allocs/op of
`README.md` and is exactly what P-332 / P-347 / P-349 target. **The constructs the ticket suspected (`rt.NotNil`, `[]any` spreads, closures of
inline-able lambdas, `rt.Widen*`, `rt.Opt`) are not a cost in the two real projects;** the only helper with a cost that a user cannot avoid is
`rt.Str`.

## Leak review (static)

| Item | Finding | Verdict |
|---|---|---|
| Goroutines started by rt | only `job.go:71` (`Launch`) and `job.go:142` (`async`). Both are children of a `Scope`, counted in a `WaitGroup` before the goroutine exists; `runScope`, `Group.Wait` and the end of a job call `cancel`, so every `context.WithCancelCause` is released. `iter.Pull` in `SeqZipWith` has `defer stop()` | no leak |
| `rt.NewGroup` | `context.WithCancel(parent)` is released by `Wait` only. A group that is never waited on keeps its context registered with a **cancelable** parent (with `context.Background` there is no registration) | low; **P-357** (documentation: `Wait` must run, or the generated `concurrent.group` shape must `defer` it; the compiler's own shape was not checked) |
| Timers | `Delay`: `timer.Stop` deferred; `runTimed`: `defer cancel(nil)`, `defer timer.Stop()` | ok |
| httpc | `Do` closes the body on a non-2xx, `Fetch` defers `Close`; a **new `&http.Client{}` per request** (shares `DefaultTransport`, so no connection leak, one small allocation per request) | **P-357** (reuse the client) |
| Global maps | `classNames` (reflect.Type -> name, filled by `init`), `kindsOfType` (per exception type): bounded by the number of types in the program. No unbounded cache found | ok |
| `Lazy` | clears `init` after the first `Get` (the closure and its captures are released) | ok |
| `HashMap` | `Remove` zeroes the entry, `compact` rebuilds entries and the bucket map when more than half are dead (a Go map would not shrink its buckets) | ok |
| `RunDeferred` | `(*list)[:n-1]` keeps the popped closure in the backing array until the function returns | trivial, **P-357** zeroes it |
| Sub-slices | `view` (`rt/bytes.go`) is the same array: `ByteArray` <-> `[]byte` conversions never copy and keep the whole array alive, exactly as a Go slice does. `SliceRange` is `a[from:last]`. `ByteBuilder.Bytes()` caps the capacity so an `append` cannot overwrite the builder | no gokotlin-specific retention |
| `defer` in a loop from a lowering | none: goldens have **1** DEFER_IN_LOOP and it is the Kotlin `defer { }` of `defer.kt` inside a `for`, which Kotlin defines as function-end. The `try` / `finally` lowering uses `func() { defer ... }()` blocks, so a loop does not accumulate defers | ok |
| Goroutines in generated code | goktmark 0, realworld 1 (`go func() { server.ListenAndServe }` stopped by `Shutdown`), genki 23: all written by the user (`go { }`), whether they stop is the program's | not a compiler smell |
| Finalizers | none in rt | ok |

The heap-growth check (`runtime.ReadMemStats` over N conversions / requests) and `leakTest` are not run (busy machine); the review above found nothing
that would make them fail, so they are a confirmation, not a search.

## Smell triage (`gen-smell-scan.go`)

| Rule | goktmark | realworld | genki (stale) | goldens | Triage |
|---|---:|---:|---:|---:|---|
| DEFER_IN_LOOP | 0 | 0 | 0 | 1 | intended (Kotlin `defer` in a loop, `defer.kt`) |
| BLANK_ASSIGN `_ = f()` | 0 | 0 | 0 | 45 | intended: P-291 (dropped `Close()` error in `use` / `finally`: `_ = f.Close()`), plus 17 `_ = element` in `mutable_list_iterable_view` where the for-each variable is unused: **a readability smell, not an allocation**; recorded as Q846 |
| BLANK_PART `x, _ :=` | 0 | 1 | 6 | 23 | `buildInfo, _ := debug.ReadBuildInfo()` (the user ignored `ok` in Kotlin); intended |
| CTX_BACKGROUND | 0 | 2 | 12 | 37 | all in user Kotlin (`context.Background()` of `main` / shutdown), none emitted by a lowering |
| GO_STMT | 0 | 1 | 23 | 8 | user `go { }` (see leak table) |
| PANIC | 27 | 22 | 219 | 798 | intended: Kotlin `throw` is `panic(<Throwable>)`, `error()` / `!!` / `check` are the same. Not `rt.Uncaught` (the only top-level handler) |
| LOOPVAR_CAPTURE | 1 | 0 | 10 | 22 | harmless since Go 1.22 (per-iteration variables; go.mod says 1.26). goktmark's one is a closure inside a lowered `all { }` loop that mentions `it` |
| ANY_TYPE (`any` density) | 85 over 52 files | 13 over 8 files | 130 over 84 files | 1041 | `any` appears for Kotlin `Any`, `...any` of Go calls and erased generics (`rt.Is[T](x any)`); 1.6 per file in goktmark. Not a smell at this density |

Real gokotlin smells found: none that costs memory. One readability item (`_ = element`).

## Recommendation: escape budget in `goldenTest`

* **No global budget.** Goldens are tiny and `println`-heavy (5934 of 17756 sites are `fmt` arguments), the counts move with the Go version
  (the repo tests 1.26 and 1.27, and `-m` wording and decisions differ) and with every unrelated lowering change, so a number would be re-baselined
  each time and tell nothing.
* **Keep and extend P-331's `.escape` pins** (8 cases today): they assert one construct at a time (`xs does not escape`, `!&rt.Pair... escapes`),
  which is stable across Go versions. Add pins for `rt.NotNil` (the P-331 guarantee is unpinned), the `rt.Str` fix and `rt.Opt`. **P-358**.
* **Project baseline outside `goldenTest`:** `scripts/gen-escape-report.sh` on goktmark and realworld, committed as a small text file per project
  next to the bench results and compared by the sentinel after a batch that touches lowerings (informational, not a gate, because the sample
  projects are outside this repo). Part of P-358.

## Baselines (P-358)

* `docs/research/escape-baseline-gokt-realword.txt`: the table of `scripts/gen-escape-report.sh` on gokt-realword's `gen/` (regenerated with the tree compiler; two runs byte-identical). The realword project's go.mod pins rt v0.9.0-alpha, which the regenerated `gen/` does not link (Q853), so the table was built against this tree's rt through a temporary `-modfile` (project untouched).
* `escape-baseline-goktmark.txt` is not stored: the tree compiler rejects goktmark's sources (Q852), so its `gen/` could not be regenerated.

## Deferred (idle machine and owner approval)

Run on 2026-12-19, see the next section (items 1 to 4; item 5 is won't fix and was not run).

```bash
# 1. goktmark: allocs/op and B/op against upstream goldmark (GM-07 / GM-08 harness; idle machine)
cd /home/caspian/development/gokotlin/goktmark
scripts/bench.sh                                                   # -bench N of both CLIs -> results/throughput.txt
(cd build/prof && go test -run xxx -bench . -benchmem -count=5)    # allocs/op, B/op (harness of docs/handoff/GM-08.md)

# 2. goktmark: alloc profile with //line mapped back to Kotlin
(cd build/prof && go test -run xxx -bench . -benchmem -memprofile /tmp/gm.mem -memprofilerate=1 -count=1)
go tool pprof -sample_index=alloc_objects -top -lines /tmp/gm.mem         # top sites, file:line are Kotlin (//line)
go tool pprof -sample_index=alloc_space -list 'Parse' /tmp/gm.mem
# the same on the reference goldmark checkout (reference/goldmark/_benchmark) for the comparison

# 3. heap growth over N conversions (HeapInuse after runtime.GC must be flat): a loop of 20 x 500 conversions
#    calling runtime.GC(); runtime.ReadMemStats(&m) between rounds; print m.HeapInuse, m.NumGC, runtime.NumGoroutine()
#    (goktmark: -bench with a -memstats flag or a _test.go in build/prof; realworld: tools/loadgen against build/gokt-realword, scrape /debug/vars)
cd /home/caspian/development/gokotlin/gokt-realword && scripts/bench.sh   # loadgen, 16 clients, 8 s, 3 rounds; read HeapInuse before / after

# 4. compiler side
cd /home/caspian/development/kotlin/gokotlin && mise exec -- ./gradlew :compiler:driver:leakTest

# 5. ohmyGO audit: not run (owner 2026-12-17, won't fix); kept for reference: read-only, pinned version, one run per gen tree
for d in goktmark gokt-realword genki; do
  (cd /home/caspian/development/gokotlin/$d/gen && \
   go run github.com/boracomet/ohmyGO/cmd/ohmygo@<pinned version> audit --json --cwd .)
done
# NOT: ohmygo install, hooks install, fix --apply, clean --apply (they write to ~/.claude / agent settings / caches).
# Compare its DEFER_IN_LOOP / BLANK_ERROR_DROP / ANY_DENSITY / CTX_BACKGROUND / GOROUTINE_NO_STOP / LOOPVAR_CAPTURE / PROD_PANIC counts with the
# table above (scripts/gen-smell-scan.go is a go/ast reimplementation, so the counts should agree up to rule details).
```

Regenerating the three `gen/` trees with the current compiler before re-running the escape report is advisable (genki is stale; realworld uses
rt v0.9.0-alpha): `gokt build` in each project, then `scripts/gen-escape-report.sh gen`.

## Idle-machine results (2026-12-19)

Tree compiler: master 6aa5c1c3 (`gokt-jvm build`), Go 1.27.5, Ryzen 7 3700X (16 threads), load 0.2 to 2.7 (the IDE's file indexer, `baloo_file`, is part of
every measurement on this machine); rt of the tree, through a `replace` in a temporary copy of each project (`/tmp/bench-work/<project>`: the projects were not
touched, `git status` identical before and after). `gen/` of both projects regenerated with the tree compiler (both compile with the tree compiler). Raw files: `/tmp/bench-results/` (item1-*, gk-mem-*, up-mem-*, item2-top.txt, item3-*, leaktest-result.xml, rw-alloc*).

### 1. allocs/op and B/op against upstream goldmark (harness `build/prof`, `go test -bench -benchmem`, 300x, 3 counts, order up / gk / gk / up)

| input | | ns/op (median, range of 6) | B/op | allocs/op |
|---|---|--:|--:|--:|
| `_data.md` | goldmark v2.2.0 | 5.73 ms (5.49 .. 5.88) | 1 441 938 | 10 625 |
| `_data.md` | goktmark | 6.55 ms (6.35 .. 6.78) | 1 393 661 | 10 828 |
| | ratio | 1.14 | **0.97** | **1.02** |
| README `-gfm` | goldmark | 3.25 ms (3.05 .. 3.30) | 649 305 | 5 936 |
| README `-gfm` | goktmark | 3.88 ms (3.77 .. 3.98) | 660 229 | 5 903 |
| | ratio | 1.19 | **1.02** | **0.99** |

The 3.7x allocs/op of the ticket's start (MK-04 / MK-22 / MK-23) is gone: P-331, P-347, P-349 brought goktmark to allocation parity (+1.9 % objects on `_data.md`,
-0.6 % on the README, B/op within 3 %). The remaining 14 to 19 % in time is not allocation; it is the CPU profile of `2026-12-goktmark-cpu-profile.md`
(interface calls, bridges, helpers near the inline budget: P-377, P-380, P-381, P-382).

### 2. Alloc profile (`-memprofilerate=1`, 30x, `alloc_objects`, `//line` maps to Kotlin)

`_data.md`, flat sites, share of all allocated objects (goktmark 357 737, upstream 351 047 over the same 31 conversions):

| goktmark site (Kotlin) | objects | % | upstream counterpart | objects | % |
|---|--:|--:|---|--:|--:|
| `ast.NewText` `ast/Inline.kt:89` | 113 058 | 31.6 | `ast.NewText` | 103 092 | 29.4 |
| `text.NewSegmentList` `text/Value.kt:608` | 51 117 | 14.3 | `text.NewBlockReader` | 25 377 | 7.2 |
| `SegmentList.add` `text/Value.kt:639` | 45 375 | 12.7 | `Lines.AppendSegment` (2 sites) + `BaseBlock.AppendSource` + `CopyOnWriteBuffer.Write` | 23 298 + 17 754 + 15 873 + 17 952 | 21.1 |
| `ast.NewParagraph` `ast/Block.kt:141` | 25 344 | 7.1 | `ast.NewParagraph` | 25 344 | 7.2 |
| `text.NewLines` `text/Value.kt:376` | 23 298 | 6.5 | (inside `AppendSegment`) | | |
| `ast.NewCodeBlock` `ast/Block.kt:226` | 23 265 | 6.5 | `NewCodeBlock` + `WithCodeBlockInfo` + `fencedCodeBlockParser.Open` | 23 265 + 23 166 + 23 166 | 19.8 |
| `ast.NewCodeSpan` + `codeSpanParser.Parse` | 17 127 + 17 094 | 9.6 | same | 17 127 + 17 094 | 9.7 |
| `parser.NewLinkLabelState` `parser/Link.kt:44` | 10 329 | 2.9 | (embedded `ast.Text` value) | 0 | |

Reading: the sites of the two programs are the same AST constructors (`NewText`, `NewParagraph`, `NewCodeSpan`, `NewListItem`, `NewEmphasis` identical to the
object); the differences are the port's own data structures, not a compiler construct. +9 966 `NewText` objects come from `LinkLabelState.ToText`
(upstream's `linkLabelState` embeds `ast.Text` by value, the port converts at the end; documented in `parser/Link.kt:41`); `SegmentList` (one object per block,
the first segment a field) replaces upstream's `[]Segment` growth and the block reader, and its total is lower than upstream's four sites together. By bytes
(`alloc_space`) the top three are `NewText` 13.8 MB (30 %), `SegmentList.add` 11.7 MB (26 %), `NewParagraph` 4.3 MB (9 %); upstream `NewText` 11.3 MB, `Lines.AppendSegment` 6.3 + 2.9 MB.
README `-gfm`: the top sites are identical in both programs (`NewText` 43 098 vs 43 098, `NewCodeSpan` / `codeSpanParser.Parse` 27 390 each, `NewParagraph` 12 540,
`NewTableCell` 11 715 vs 11 716, `NewListItem` 5 907 vs 5 907). **No rt helper (`rt.NotNil`, `rt.Pair`, `rt.Ptr`, `rt.Str`, `rt.Widen*`) is in the top 14 of either input;** the only rt
site is `rt.NewByteBuilder` (5 820 objects, 1.6 %, upstream's `CopyOnWriteBuffer` is the counterpart). The static table above (class instances are the cost) is confirmed at run time.

### 3. Heap growth

goktmark (throwaway `heap_test.go` in a temp copy of `build/prof`): 20 rounds of 500 conversions into a reused buffer, `runtime.GC()` twice then `ReadMemStats` after each round.

| program, input | round 0 | round 1 | round 5 | round 10 | round 20 | goroutines |
|---|--:|--:|--:|--:|--:|--:|
| goktmark `_data.md`, HeapInuse KiB | 1152 | 1464 | 1472 | 1504 | 1536 | 2 |
| goktmark `_data.md`, HeapAlloc KiB | 735 | 1014 | 1036 | 1044 | 1058 | 2 |
| goktmark README `-gfm`, HeapInuse KiB | 1160 | 1312 | 1296 | 1352 | 1328 | 2 |
| goktmark README `-gfm`, HeapAlloc KiB | 679 | 814 | 822 | 822 | 835 | 2 |
| goktmark, a new `Markdown` per conversion (100 per round), HeapInuse KiB | 1168 | 1296 | 1296 | 1296 | 1296 | 2 |
| goldmark `_data.md`, HeapInuse KiB | 1192 | 1736 | 2256 | 2248 | 2264 | 2 |
| goldmark README `-gfm`, HeapInuse KiB | 1888 | 2032 | 1968 | 2032 | 2040 | 2 |

After round 1 the heap is flat in all three goktmark series (`_data.md` HeapAlloc 1036 -> 1058 KiB between round 5 and round 20, +22 KiB over 7 500 conversions, about 3 B per conversion: runtime bookkeeping, no per-conversion retention; the
fresh-`Markdown` series is exactly flat at 1296 KiB, so nothing is retained per parser). 10 000 `_data.md` conversions: 6 100 GCs, no growth. Upstream behaves
the same (and keeps a higher HeapInuse: 2.2 MB against 1.5 MB).

gokt-realword, both servers (`/tmp/bench-results/rw-heap.sh`): 4 rounds of 8 s, 16 clients, per scenario; after each round `/debug/pprof/heap?gc=1`, then
`/debug/vars` memstats and the goroutine count. HeapInuse KiB after the forced GC (reference Go server `ref`, gokotlin `gokt`):

| scenario | server | round 0 | 1 | 2 | 3 | 4 | requests per round | goroutines |
|---|---|--:|--:|--:|--:|--:|--:|--:|
| articles | ref | 2312 | 4096 | 4120 | 3824 | 4224 | ~10.5 k | 7 |
| articles | gokt | 2448 | 4456 | 4568 | 4520 | 4368 | ~10.2 k | 7 |
| login | ref | 2272 | 4336 | 4264 | 4256 | 3776 | ~55 k | 7 |
| login | gokt | 2456 | 4304 | 4432 | 2712 | 4232 | ~68 k | 7 |
| article | ref | 2552 | 4192 | 4496 | 4488 | 4288 | ~27.6 k | 7 |
| article | gokt | 2344 | 4384 | 4376 | 4496 | 4488 | ~28.1 k | 7 |

Flat after round 1 (one step from the empty database to the working set, equal in both servers; the +-400 KiB wobble is the size classes after a GC and is as large in `ref`).
Goroutines 7 at every snapshot, `Sys` 20.5 to 24.9 MB for both. No leak in the realworld server either: about 800 000 requests in total.

### 4. Compiler side: `./gradlew :compiler:driver:leakTest` (tree 6aa5c1c3, `--rerun-tasks`)

Pass (47 s): `WarmHeapTest`, 8 rounds of compilations in one JVM, **16 MB retained after a full collection in every round** (`leaktest-result.xml`).

### Run-time allocation of gokt-realword (articles scenario, `/debug/pprof/allocs`, 8 s, 16 clients)

| server | requests | Mallocs total | per request | TotalAlloc | top flat sites |
|---|--:|--:|--:|--:|---|
| ref | 10 761 | 12 822 678 | ~1190 | 708 MB (66 KB / request) | `stringslite.Clone`, `sqlite.rows.Next`, `columnText`, `time.newParseError`, `libc.GoString` (all in modernc sqlite / time) |
| gokt | 9 508 | 15 927 715 | ~1675 | 608 MB (64 KB / request) | `sqlite.Rows_listRow` (Queries.kt) 15 %, `columnText`, `stringslite.Clone`, `rows.Next`, `time.newParseError`, `Placeholders`, `queries_listResponse` |

Mallocs per request +41 %, bytes per request -3 %. Cause in the generated Go (`sqlite/Queries.go:211`): `Rows_listRow` has a local `createdAt := &time.Time{}` for the Kotlin
`var createdAt = Time()`, passes `&createdAt` (a `**time.Time`) to `Scan`, so each time column costs the `&time.Time{}`, the moved-to-heap pointer variable
and the `*time.Time` that `database/sql` allocates for the `**T`; the reference scans into a `time.Time` field. The pattern is the user's (`Time()` as the initial value, a Go struct bound as a
class = pointer, ADR-0055 did not change bound Go structs), not a lowering. The p99 of `articles` is 2x the reference (55 ms against 30 ms, `article` 19.8 against 10.3 ms, while p50 is 15 to 25 %
better and `login` p99 is better): not explained by the allocation profile; explained by P-398 (section "P-398: realworld p99 tail"): the port's read handlers hold the only connection in a transaction.

## P-398: realworld p99 tail (2026-12-19)

Cause: **project-side, not gokotlin.** The port runs its two read handlers (`GET /api/articles`, `GET /api/articles/{slug}`) inside `db.transaction { ... }`; the Go reference runs the same queries on the pool without a transaction. With `db.SetMaxOpenConns(1)` (both servers, in-memory SQLite) a transaction holds the only connection for the whole request, and `database/sql` hands a freed connection to a **random** waiter (`connRequests.TakeRandom()`, `database/sql/sql.go`). That makes the tail.

Setup: tree compiler at master 68632f27 (`gokt-jvm build`, rt of the tree through `replace`), Go 1.27.5, Ryzen 7 3700X (16 threads), load 0.2 at the start; loadgen and server share the machine (16 clients, 8 s per run, A B B A, `/tmp/p398-work/gokt-realword`, a copy: the owner's repo `git status` identical before and after). Raw files: `/tmp/p398-results/` (`a*-<server>-<scenario>.txt`, `repro.txt`, `gctrace/`, `e1-*`, `e2-*`, the two diffs `e1-ref-tx.diff`, `e2-port-no-tx.diff`, scripts `run.sh`, `abba.sh`).

### Reproduced (A B B A, both orders, 4 runs per server and scenario)

| scenario | server | p50 (4 runs) | p99 (4 runs) | rps |
|---|---|---|---|---|
| articles | Go reference | 10.9 .. 11.5 ms | 28.9 .. 30.6 ms | 1280 .. 1343 |
| articles | gokotlin | 8.8 .. 9.6 ms | 53.9 .. 61.6 ms | 1165 .. 1299 |
| article | Go reference | 4.16 .. 4.37 ms | 10.0 .. 10.2 ms | 3447 .. 3604 |
| article | gokotlin | 3.09 .. 3.28 ms | 19.0 .. 19.9 ms | 3476 .. 3646 |

The gap is stable (2x), not noise.

### Ruled out: GC

`GODEBUG=gctrace=1`, `articles`, 8 s, both servers (`gctrace/`): reference 564 / 573 GCs, gokotlin 439 / 440 (fewer, both 4 MB goal, 3->3->1 MB), stop-the-world 0.02 to 0.1 ms, concurrent phase 0.2 to 0.5 ms, 0 to 1 % CPU. No assist or pause explains a 25 ms excess. The extra mallocs per request (+41 %, the `**time.Time` scans) cost p50 / throughput at most; the port's p50 is lower anyway.

### Mechanism and the numbers it predicts

1. The reference's two read handlers use `sqlite.New(db)` (`article.go:204`, `:487`): every statement takes and returns the single connection, about 8 round trips per `articles` request. The port (`Article.kt`, `handleGetArticles`, `handleGetArticlesSlug`) wraps the same 6 to 8 queries in one transaction (`BeginTx` .. `Commit`): one connection wait per request, held for the whole request.
2. Closed system, 16 clients, 15 waiters. A freed connection goes to a random waiter, so a request that waits once waits a geometric number of rounds: P(still waiting after k rounds) = (14/15)^k. The 99th percentile is at k = ln 0.01 / ln(14/15) = about 66 rounds. One round is one request's service time: `articles` 1 / 1200 rps = 0.83 ms, so p99 about 55 ms (measured 54 .. 62 ms); `article` 1 / 3550 rps = 0.28 ms, so p99 about 18.6 ms (measured 19.0 .. 19.9 ms). The median is 10 rounds (7.5 ms, 2.8 ms; measured 9.4 and 3.2): a winner-take-all lottery is faster at the median and worse in the tail. The reference draws about 8 times per request, which averages the lottery out (p99 / p50 = 2.7 against 6).
3. Not a compiler cost: the same Kotlin source with a transaction and the same Go source with a transaction behave the same (E1); the port without the transaction behaves like the reference (E2).

### Experiments (copies only, A B B A, 8 s, 16 clients)

| experiment | change | p50 | p99 | rps |
|---|---|---|---|---|
| E1 `articles` | reference **with** a `BeginTx` around the queries (`e1-ref-tx.diff`) | 10.5 .. 10.7 ms (ref 11.0 .. 11.3) | **62.1 .. 64.8 ms** (ref 29.1 .. 30.3) | 1089 .. 1096 (ref 1300 .. 1339) |
| E2 `articles` | port **without** the transaction: `Queries` over `DB` instead of `Tx` in the two read handlers (`e2-port-no-tx.diff`) | 11.5 .. 12.0 ms (port 9.4 .. 9.7) | **30.4 .. 31.8 ms** (port 56.2 .. 60.6) | 1225 .. 1290 (port 1183 .. 1225) |
| E2 `article` | the same | 4.31 .. 4.36 ms (port 3.23) | **10.27 .. 10.32 ms** (port 19.5 .. 19.7) | 3450 .. 3472 (port 3546 .. 3549) |

E1 moves the Go reference from 30 to 63 ms (its p99 becomes worse than the port's); E2 moves the port from 57 to 30.6 ms and from 19.6 to 10.3 ms, to the reference's numbers to within 0.3 ms, p50 included. Throughput is the same within 5 % in all four configurations: the transaction only changes who waits, not the work. (E1 only wraps the unfiltered path; the filtered path would take a second connection and deadlock with one connection, which the loadgen does not use.)

### Not done

`go tool trace`: not needed once E1 / E2 reproduce and remove the gap; the connection-wait arithmetic is from the `database/sql` source, not a measured `db.Stats().WaitDuration` (an easy check for the owner: `expvar` of `db.Stats()`).

### Verdict

Not a gokotlin cost: no compiler or rt change moves the tail. **Project-side suggestion for the port** (owner applies): run the read handlers `handleGetArticles` and `handleGetArticlesSlug` (and the other read-only ones: feed, comments, profile, tags) on `DB` instead of `db.transaction { }`, as the reference does. `Queries` takes a `Tx` only because the write handlers need one; keep a `Queries(DB)` next to `Queries(Tx)` (the DSL has `queryAll` / `queryFirst` / `queryValue` / `execContext` on `DB` and `Tx` alike, so the class body is the same). Keep a transaction only where several statements must see one snapshot; the reference reads without one. Alternatively `db.setMaxOpenConns(n)` with a file database: not the benchmark's setup.

A note for the docs, not a ticket: a `db.transaction { }` around a read on a one-connection pool serialises requests and gives a long tail under concurrent load (documented Go behaviour). Whether `docs/` should say so is the owner's call.


### Decision (owner, 2026-12-19): transactions in both servers

The port keeps `db.transaction { }` in every handler. A read transaction is not about rollback but about one snapshot: the article list reads rows
and a total count, an article reads the article, its tags, the favourite count and flag, and without a transaction a concurrent write can make these
disagree. The two delete handlers of the reference (article, comment) read, check the author and delete in separate statements, a race without a
transaction. The reference was inconsistent (transactions in `tags`, `profile`, `user`, the writes; none in the six handlers above), so the
comparison measured two designs. The reference in `gokt-realword/reference/realworld.go` now opens a transaction in those six handlers (same
pattern as its other handlers: `BeginTx`, deferred `Rollback`, `Commit` before the response; `listArticlesWithFilters` takes `sqlite.DBTX` so it
runs in the transaction instead of waiting for the only connection). `go vet`, `go build` and its tests pass. Expected p99 with the change: as E1
(the reference with a transaction, 62 to 65 ms on `articles`), i.e. the same tail as the port: the tail is a property of one connection plus one
transaction per request, not of gokotlin. Re-measure at the next bench run.

## Findings of the idle-machine part

* goktmark has allocation parity with goldmark (allocs/op 1.02x / 0.99x, B/op 0.97x / 1.02x); no hot-path `rt` helper allocates; the remaining time gap (1.14 / 1.19) is not memory.
* No leak: goktmark heap flat over 10 000 conversions (and over 2 000 with a new parser each), realworld flat over ~800 000 requests with 7 goroutines throughout, the compiler's warm heap constant (16 MB).
* Fixable-pattern candidates (not ticketed by this note): the `Scan` target of a bound Go struct (`var t = Time()`, 3 extra allocations per time column and row), and the p99 tail of the realworld `articles` / `article` scenarios.

## Follow-ups

* P-356 rt.Str: no boxing for `"$x"` of a nullable value.
* P-357 rt resource hygiene: reuse the http.Client, zero the popped deferred closure, `Group` without `Wait`.
* P-358 Escape pins for the rt helpers and a per-project baseline of the escape report.
* Q845 .. Q847 in `docs/open-questions.md`.
* Existing and unchanged by this note: P-349 (`Pair` results), P-332 / ADR-0055 (struct values for classes).
