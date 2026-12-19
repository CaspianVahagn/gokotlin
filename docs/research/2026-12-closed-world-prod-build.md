# Closed-world `gokt build --prod`: counts, prototype, bench (P-389, 2026-12-19)

Question: in a build that treats the program as closed (every class of the program and its libraries known), how many interface
calls and type tests can the backend decide from the class hierarchy alone, and does turning them into direct calls make goktmark
faster, alone and next to Go PGO (P-379)? Result: **the decidable sites are almost all of one kind (an interface with one implementation),
the static devirtualisation of them gives 1.4 to 2.2 % on goktmark (under the 3 % bar), PGO alone gives 3 to 7 %, both together 6.4 to 10.2 %.**
Recommendation (ADR-0057, Proposed): PGO first (P-379 phase 2); `--prod` deferred. Raw files: `/tmp/p389-results/` (list at the end).

## Method

- Compiler: this tree (master `ca20558d`), `cli/build/install/gokt/bin/gokt-jvm build --no-cache` in copies of the three projects under
  `/tmp/p389-work/` (rsync without `build/`; `go.mod` with `replace .../rt => <tree>/rt`). Go 1.27.5, 16 threads. The project repositories were
  not touched (`git status --short` and `HEAD` identical before and after, `status-before-*.txt` / `status-after-*.txt`).
- **Count (step 1).** A throwaway pass (deleted, `prototype.patch` keeps it) ran in the driver after the last lowering, over the lowered IR of every
  compile of the build (genki: the library-mode compile of the library and the program's compile; the start-up AOT sample compile is dropped). It wrote
  every class (kind, modality, `fun`, supertypes), every member call (owner class, the Go form IrToGo gives it: a value receiver, `self` of an open
  class, `this` of an interface, or static), every SAM conversion and every `is` / `!is` / `as` / `as?` / implicit cast (target, static operand type,
  and, inside a `when`, the `is` targets tested before on the same variable). `classify.py` joins the compiles (the closed world of genki is library +
  program) and computes per Go-interface class (a Kotlin interface or an open / abstract / sealed class, ADR-0002) its concrete implementations: every
  non-abstract class or object below it, plus the `fun interface`'s own func type when a lambda is SAM-converted to it.
  - kind (a): call on an open / abstract class without a subclass; kind (b): exactly one implementation; `n2` / `n3+`: two / more (stays dynamic).
  - kind (c): a type test or cast whose operand is a Go interface value and whose result the hierarchy decides (operand's implementations, minus the
    ones a preceding `when` branch excluded, all inside or all outside the target), and casts to a target with one implementation (a concrete
    `x.(*K)` instead of an interface assertion). An implicit cast that only drops `?` (same class) is no Go assertion and is listed apart.
- **Profile share.** `build/prof` harness of goktmark (`BenchmarkData`, `BenchmarkReadmeGFM`, 1500 ops each, `-cpuprofile`) built from the default `gen/`;
  `go tool pprof -lines -top -nodefraction=0` gives flat seconds per Kotlin `file:line` (the `//line` mapping); `share.py` sums the lines that hold a
  site of each kind. Flat on the line is an upper bound for the dispatch cost (other expressions of the line count too); cum is printed but double-counts
  nested lines and includes the callee, so it is not used.
- **Prototype (step 2).** Throwaway, in `ClassCodegen.call` (the member call on a receiver that is not `this`): when the owner class of the callee has
  exactly one implementation `K` in the closed set (a final, non-generic, non-value class, or the SAM func type), the receiver is wrapped in the type
  assertion `recv.(*K)` (`recv.(NodeRendererFunc)`), so Go sees a call of a concrete method it can inline. The closed set is computed once per compile
  from the lowered IR. Two Go constraints showed up at once:
  1. **Import cycles.** `ip.(*extension.linkifyParser)` in package `parser` imports `extension`, which imports `parser`: `gokt build` stops with
     "Kotlin packages depend on each other". The prototype devirtualises only when `K` is in the caller's package or in the package of the interface
     (the caller already depends on the interface's package transitively, so no new cycle). 150 of the 155 kind (b) sites pass.
  2. **Unexported implementations.** `text.blockReaderImpl` (a Kotlin `private`/`internal` class) cannot be named from `parser`. The prototype's `gen/`
     got three hand-added exported aliases (`type P389blockReaderImpl = blockReaderImpl` in `text`, `util`, `parser`) and the three assertion types
     were renamed with `sed`; a production version needs a generated exported name or helper per such class.
  `gofmt -l` empty, `go vet ./gen/...` clean on the prototype `gen/`.
- **Bench.** Four binaries from the two `gen/`: default (`-pgo=off`), default + PGO (merged profile of the default build's two harness profiles,
  `pgo-merged.pgo`), prototype, prototype + PGO (merged profile of the prototype's own harness profiles, `pgo-proto-merged.pgo`). Set 1: goktmark's
  `scripts/bench.sh` (`RUNS=3`, `N_DATA=300`, `N_GFM=500`, goldmark beside every run), order D P G PG PG G P D twice (16 runs, 6 x 2 = 12 measurements
  per variant and input). Set 2: 10 rounds, each round every binary and goldmark once per input in `-bench` mode, order rotated per round; paired
  change against the default of the same round. Load (`uptime`, 1 min) 1.11 to 1.55 during set 1, 0.80 to 1.55 during set 2 (owner IDE only).

## Step 1: counts

Go-interface classes and their implementations in the closed world:

| project | classes | Go-interface classes | no subclass (a) | 0 impl. | 1 impl. | 2 impl. | 3+ impl. | SAM conversions |
|---|--:|--:|--:|--:|--:|--:|--:|--:|
| goktmark | 228 | 47 | 0 | 0 | 22 | 10 | 15 | 60 |
| genki (library + `app/`) | 286 | 19 | 0 | 5 | 8 | 4 | 2 | 0 |
| gokt-realword | 41 | **0** | 0 | 0 | 0 | 0 | 0 | 0 |

Interface calls (Go method calls on an interface value, static sites in the lowered IR; static calls on `this` and private members are excluded):

| kind | goktmark | genki | gokt-realword |
|---|--:|--:|--:|
| (a) open / abstract class without subclass | **0** | **0** | 0 |
| (b) one implementation, Kotlin interface | 155 | 53 | 0 |
| (b) one implementation, abstract class (`self` + value) | 0 | 5 + 3 | 0 |
| no implementation in this program (dead in the closed world) | 0 | 29 | 0 |
| two implementations (stays dynamic) | 393 | 12 | 0 |
| three or more (stays dynamic) | 416 (7 via `self`) | 4 | 0 |
| total | 964 | 106 | 0 |

goktmark's kind (b) by interface: `parser.Context` -> `ParseContext` 84, `text.BlockReader` 14, `renderer.Context` -> `RenderContext` 14,
`util.BytesFilter` 13, `renderer.NodeRenderer` (SAM func type only) 5, 16 more with 1 to 4 sites. The two-implementation group is dominated by
`text.Reader` (356 sites, `readerImpl` / `blockReaderImpl`), the 3+ group by `util.BufWriter` 198 and `ast.Node` 156. genki: `cli.TuiApi` 31,
`runs.EventSink` 11, `plugins.Logger` 8; the plugin interfaces (`Plugin`, `TriggerSource`, `ActionHandler`, ...) have no implementation in
`app/`'s closed world (implemented only by the examples), so their 29 calls never run there.

Type tests and casts with a Go assertion (operand is an interface value):

| kind (c) | goktmark | genki |
|---|--:|--:|
| decided true by the hierarchy (operand's only implementation is the target, e.g. `pc is ParseContext` on a `parser.Context`) | 23 | 0 |
| decided by a preceding `when` branch (the last `is` of a chain) | 1 | 3 (sealed `Node`) |
| decided false (target has no implementation here) | 0 | 8 |
| target with one implementation (concrete assertion instead of an interface one) | 6 | 0 |
| interface target, dynamic | 52 | 2 |
| final-class target, dynamic (already a concrete assertion) | 168 | 351 |
| implicit cast that only drops `?` (no assertion) | 119 | 18 |

genki's three decided `when` tests are over a `sealed` hierarchy, decidable in the open world as well (a sealed class is closed by Kotlin). goktmark uses no
sealed class in a test; nothing in kind (c) depends on `sealed` there.

**CPU share (goktmark, default build).** Flat samples on the Kotlin lines that hold a site, of all samples (`_data.md` 11.16 s, README `-gfm` 6.44 s):

| sites | lines | `_data.md` flat | README `-gfm` flat |
|---|--:|--:|--:|
| all interface calls | 909 | 15.1 % | 16.0 % |
| kind (b) calls | 153 | **4.7 %** | **5.8 %** |
| two implementations | 387 | 3.4 % | 2.6 % |
| three or more | 383 | 7.2 % | 7.8 % |
| kind (c) decided | 22 | 0.1 % | 0.2 % |
| kind (c) target with one implementation | 6 | 0.0 % | 0.5 % |
| runtime `getitab` + `itabTableType.find` + `typeAssert` | | 1.3 % | 2.3 % |

Hottest kind (b) lines: `Parser.kt:962` / `:986` `pc.lastOpenedBlock` (0.10 + 0.09 s), `Html.kt:255` `rc.get` (0.08 s), `Parser.kt:1169` / `:1186` /
`:1204` `BlockReader.position` / `advance` / `setPosition`, `Renderer.kt:230` `NodeRenderer.render`. These are the same sites PGO devirtualises
(P-379 note: `pc.LastOpenedBlock -> (*ParseContext)`, `block.Advance -> (*blockReaderImpl)`, `f.Render -> NodeRendererFunc.Render`).

## Step 2: prototype and bench

Prototype: 150 of the 155 kind (b) sites became `recv.(*K).M(...)` (149 changed lines in `gen/`, `proto-gen.diff`). Kind (a) had no site to
prototype in any of the three projects. Effect on Go's inliner (`-m=2 -d=pgodebug=1`, module packages):

| build | `inlining call to` sites | PGO-devirtualised interface calls | hot functions with raised budget | binary bytes |
|---|--:|--:|--:|--:|
| default | 6 105 | 0 | 0 | 5 388 002 |
| default + PGO | 6 738 | 61 | 214 | 5 573 104 |
| prototype | 6 301 (+196) | 0 | 0 | 5 392 815 (+0.1 %) |
| prototype + PGO | 6 982 | 32 | 201 | 5 588 806 |

Set 1 (`bench.sh`, A B C D D C B A twice, 12 measurements per cell; ms/op median, range; "ratio" is goktmark / goldmark of the same run, median):

| variant | `_data.md` ms/op | change | ratio | README `-gfm` ms/op | change | ratio |
|---|--:|--:|--:|--:|--:|--:|
| default | 6.203 (5.952 .. 6.289) | | 1.127 | 3.713 (3.629 .. 3.799) | | 1.182 |
| prototype (kind b) | 6.098 (5.936 .. 6.149) | **-1.7 %** | 1.105 | 3.633 (3.537 .. 3.691) | **-2.2 %** | 1.176 |
| PGO | 6.009 (5.827 .. 6.112) | **-3.1 %** | 1.098 | 3.446 (3.311 .. 3.600) | **-7.2 %** | 1.095 |
| prototype + PGO | 5.807 (5.617 .. 6.105) | **-6.4 %** | 1.059 | 3.408 (3.303 .. 3.474) | **-8.2 %** | 1.073 |

Set 2 (interleaved `-bench`, 10 rounds; paired change against the default of the same round, median and IQR):

| variant | `_data.md` ms/op | paired change (IQR) | README `-gfm` ms/op | paired change (IQR) |
|---|--:|--:|--:|--:|
| default | 6.205 (5.953 .. 6.375) | | 3.718 (3.636 .. 3.764) | |
| prototype | 6.085 (6.009 .. 6.224) | **-1.4 %** (-3.4 .. +0.4) | 3.634 (3.476 .. 3.736) | **-1.7 %** (-3.6 .. -0.3) |
| PGO | 5.948 (5.721 .. 6.198) | **-4.3 %** (-6.3 .. -1.4) | 3.469 (3.344 .. 3.536) | **-6.6 %** (-8.0 .. -5.6) |
| prototype + PGO | 5.802 (5.633 .. 5.885) | **-6.9 %** (-8.4 .. -5.0) | 3.356 (3.307 .. 3.426) | **-10.2 %** (-10.8 .. -7.9) |
| goldmark (no PGO) | 5.511 | -12.0 % | 3.122 | -16.4 % |

Allocations unchanged in all variants (10 828 / 5 903 allocs/op). Reading:

- The static devirtualisation of kind (b) alone is **1.4 to 2.2 %**, with ranges that overlap the default's (set 2's IQR on `_data.md` crosses zero).
  It recovers less than half of the 4.7 to 5.8 % flat that the lines hold, which is expected: the call stays (now direct), only the indirect jump and
  the lost inlining go.
- PGO alone is **3.1 to 7.2 %** (P-379's idle-machine measurement this morning: 4.9 / 5.0 %), above the bar, and it reaches the same sites with a guard.
- The two stack: prototype + PGO is 1.0 to 3.6 points better than PGO alone (`_data.md` 3.3 / 2.6, README 1.0 / 3.6 in set 1 / set 2) (PGO devirtualises 61 calls on the default build and 32 on the prototype,
  and spends the freed hot budget elsewhere). goktmark / goldmark goes from 1.13 / 1.18 to 1.06 / 1.07.

**Parity.** `scripts/parity.sh` in the prototype copy (corpus from this tree's `docs/`, the same files as master's): 2142 runs, **0 differences**
with the prototype binary and 0 with prototype + PGO (`parity-proto.log`, `parity-proto-pgo.log`).

## What a production version would have to handle (found by the prototype)

1. Package graph: a direct call or concrete assertion names `K`; allowed only when `K`'s Go package is the caller's or the interface's (no new
   import edge). 4 of 155 goktmark sites fall out by this rule (`InlineRejecter`, `UnsafeScanner`, `ASTTransformer`, `Renderer`: implementations in
   `extension` / `renderer/html` called from `parser` / the root package); the fifth not rewritten is `LinkDefinition.toString()`, an `Any` member that
   IrToGo prints through rt, not as a method call.
2. Visibility: an unexported implementation in another package needs an exported name (alias or a generated `asK(x I) *K` helper in `K`'s package);
   in a program this adds exported Go API that nobody else imports, in a library build it would be a promise (so not in library mode anyway).
3. Nil receiver: `x.(*K)` on a nil interface panics with Go's `TypeAssertionError` where the interface call panicked with a nil dereference
   (gokotlin's NullPointerException mapping). Kotlin code reaches a null non-null receiver only through `lateinit` and Go values, but the panic
   kind would differ (Q991). A comma-ok helper (`k, _ := x.(*K); return k`) is no fix either: a method that reads no field runs on a nil `*K` without any panic. The helper has to fail on nil as the interface call does.
4. Tests: test sources and fixtures add implementations (fakes of an interface); `gokt test --prod` must close over main + tests + fixtures, so its
   `gen/` of main code differs from `gokt build --prod`'s.
5. Libraries (ADR-0045 B'): library mode assumes the open world (P-198d rule 7), and the library compile does not see the program's subclasses.
   A closed-world library compile needs the program's implementations of the library's types as an input (and a cache key part), or all sources
   in one compile (the removed A path).
6. Hand-written Go in the program's module can implement a Kotlin interface (the P-354 markers are exported) and break the closed set without
   gokt seeing it (Q990).

## Conclusion

- Kind (a) does not occur in the three projects (no open class without a subclass); kind (c) is a few dozen static sites with 0.1 to 0.5 % of
  goktmark's samples; gokt-realword has no class hierarchy at all (0 Go-interface classes), and genki is not CPU-bound.
- Kind (b) is the only lever: **-1.4 to -2.2 %** on goktmark alone, under the 3 % bar; PGO alone reaches **-3.1 to -7.2 %** on the same sites with a
  profile; together **-6.4 to -10.2 %**.
- So the ticket's stop rule does not force won't fix (PGO reaches 3 %), but the closed world is not worth a second build mode now: PGO gets most of
  the gain without a new compile path, and `--prod` adds 1 to 3.6 points on top only for CPU-bound, interface-heavy programs that already use PGO.
  ADR-0057 (Proposed) describes the mode for when that becomes worth it.

## Raw files (`/tmp/p389-results/`)

- `count-{goktmark,genki-app,gokt-realword}.tsv` (dumps), `classify.py`, `classify-all.txt`, `sites-*.tsv` (classified sites), `share.py`,
  `share-goktmark.txt`, `b-sites-by-class.txt`
- `cpu-default-{Data,ReadmeGFM}.out`, `lines-default-*.txt`, `pgo-merged.pgo`, `cpu-proto-*.out`, `pgo-proto-merged.pgo`
- `prototype.patch` (the throwaway count pass, closed set and call-site rewrite; not in the tree), `proto-gen.diff`
- `m2-*.txt` (`-m=2 -d=pgodebug=1` of the four builds)
- `bench-all.sh`, `bench-NN-<variant>.txt` (set 1), `bench-uptime.txt`, `agg.py`, `bench-summary.txt`; `bench-alone.sh`, `alone.txt`, `alone-summary.txt` (set 2)
- `parity-proto.log`, `parity-proto.txt`, `parity-proto-pgo.log`
- `status-{before,after}-*.txt` (sample repositories)
