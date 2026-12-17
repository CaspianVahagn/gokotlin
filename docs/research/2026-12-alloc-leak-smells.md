# P-338 · Allocations, leak patterns and Go smells in generated Go (static part)

Date 2026-12-17. Status: the static part is done; benches, pprof, heap-growth runs are deferred (last section); the ohmyGO audit is not run (owner, 2026-12-17: won't fix, the smell scan covers its rules). Nothing in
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

Nothing below was run.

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

## Follow-ups

* P-356 rt.Str: no boxing for `"$x"` of a nullable value.
* P-357 rt resource hygiene: reuse the http.Client, zero the popped deferred closure, `Group` without `Wait`.
* P-358 Escape pins for the rt helpers and a per-project baseline of the escape report.
* Q845 .. Q847 in `docs/open-questions.md`.
* Existing and unchanged by this note: P-349 (`Pair` results), P-332 / ADR-0055 (struct values for classes).
