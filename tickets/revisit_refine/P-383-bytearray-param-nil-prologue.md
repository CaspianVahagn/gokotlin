# P-383 · Non-null `ByteArray` parameters: drop or shrink the `if p == nil { p = []int8{} }` prologue (P-368 cause 9, measure first)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, P-368 owner decision) |
| Depends on | owner decision |
| Route | research -> major |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` (cause 9, "Owner decisions"), ADR-0019 (nil collections) |

## Goal
A non-null `ByteArray` (and other slice) parameter costs no prologue where Kotlin code can never pass null, keeping the guarantee for values that come from Go.

## Scope
- in: measure first (inline cost added to small functions like `textWriter.Write_`, `renderText`; `-gcflags=-m=2` before / after on goktmark; bench A B B A). Then the decision: keep the prologue only on exported functions and Go-facing bridges (where Go may pass nil), drop it for unexported / Kotlin-only callers, or make nil and empty indistinguishable for read-only uses (ADR-0019 says what null means for a collection).
- out: nullable `ByteArray?` (unchanged).

## Acceptance criteria
- [ ] measurement in the completion note; close as won't fix (CHANGELOG) if the gain is not measurable.
- [ ] otherwise: owner decision recorded (ADR-0019 amendment), golden `bytearray_param_prologue`, exported functions keep the guarantee.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Measurement (2026-12-19)

Phase 1 of the ticket (measure only, no behaviour change). Tree: master `b4bedcab` (rsync copy), goktmark `c0e62a3` copied to `/tmp/p383/gm` (the owner's
`gen/` and `build/goktmark` untouched: `diff -r` / `cmp` against backups clean). Raw data in `/tmp/p383/` (`bench-1.txt`, `bench-2.txt`, `m2-*.txt`,
`inline-A-vs-*.txt`, `prologues-*.tsv`).

**Where the prologue comes from.** `IrToGo.varargEntry` emits `if p == nil { p = T{} }` (`nilToEmpty`) for (1) a vararg whose body may show the nil
(`EmptyVarargs.mayShowNil`, P-325) and (2) a non-null array / list / map / set parameter for which `GoNilReads.needsEntry` holds (P-346, Q799): the function
is one Go may call (a lambda that is not only invoked locally, a function named by a reference, an implementation of a Go interface method) **and** some read
of the parameter may reach a place where nil is `null`. A plain function called only from Kotlin never gets one, exported or not.

**Sites in goktmark** (tree compiler): 39 entry prologues. 7 are varargs of constructors / option builders (`NewCommonMark(opts...)`, `NewLinkifyParser`, ...,
not hot, not part of this measurement). 32 are P-346 entries: 26 private render functions named by a reference (`NodeRenderer(::renderText)`, `renderHeading`,
`renderTableCell`, ...), 3 lambdas (the two `RenderContext.RenderFunc` closures of `Helper.Render`, the `NodeRendererFunc` of `footnoteDecorator.Decorate`), 3 `Write_`
of classes that implement `io.Writer` through `BufWriter` (`textWriter`, `hTMLWriter`, `linkURLWriter`).

**Variants.** A = tree compiler. B1 "unexported" = throwaway patch dropping the P-346 prologue where the function is a lambda or not `public` (removes 29:
the render functions and the lambdas; keeps the 3 `Write_`). B2 "all" = dropping every P-346 prologue (removes all 32). Varargs unchanged in all three.
Generated Go of A was byte-identical before and after the patch with the switch off; the three binaries produce byte-identical HTML for both inputs.
Binaries built with `GOWORK=off go build -modfile=<go.mod + replace rt => tree rt>`, Go 1.27.5, `gofmt -l` empty and `go vet` clean for all three.

**Inline cost** (`go build -gcflags=example.com/goktmark/...=-m=2`, per package): each prologue costs exactly 8 inline-cost units. 32 functions change cost,
all by -8; **no function crosses the budget (80) either way** (0 flips; `can inline` 1351 and `inlining call` sites 6105 in all three variants). The named
functions: `textWriter.Write_` 681 -> 673, `renderText` 1094 -> 1086, `hTMLWriter.Write_` 306 -> 298, `linkURLWriter.Write_` 132 -> 124 (the smallest
non-inlinable one), the render functions 279..2505; the lambdas are inlinable already (`Decorate.func1` 74 -> 66, `Helper.Render.func1/2` 144 -> 136).
Text segment -1.26 KB (of 3.27 MB). Escape analysis: the only difference is the `[]int8{}` of the prologue ("escapes to heap", zero-size: `runtime.zerobase`,
no allocation); allocs/op identical in every run (10828 / 5903).

**Throughput** (goktmark `-bench` mode, same inputs and N as `scripts/bench.sh`: `_data.md` N=300, README `-gfm` N=500; fresh process per measurement;
10 rounds `A B1 B2 B2 B1 A`, then 10 rounds in the reverse order `B2 B1 A A B1 B2`; no gokotlin-P198 process ran, no waits; baloo / desktop only):

| input | variant | median ns/op (n=40) | vs A (median) | paired per round (n=20): median, mean ± sd, B faster in |
|---|---|---|---|---|
| `_data.md` | A | 6194856 (sd 2.2 %) | | |
| `_data.md` | B1 unexported | 6092744 (sd 2.0 %) | -1.65 % | -1.30 %, -1.10 ± 1.43 %, 17/20 |
| `_data.md` | B2 all | 6121882 (sd 1.8 %) | -1.18 % | -0.55 %, -0.55 ± 1.81 %, 11/20 |
| README `-gfm` | A | 3662289 (sd 1.5 %) | | |
| README `-gfm` | B1 unexported | 3685370 (sd 1.9 %) | +0.63 % | +0.69 %, +0.66 ± 1.62 %, 5/20 |
| README `-gfm` | B2 all | 3728519 (sd 2.1 %) | +1.81 % | +1.66 %, +1.69 ± 1.80 %, 5/20 |

Both orders gave the same signs. The effect is not monotone in the code removed: B2 removes strictly more than B1 (B1 plus the three `Write_` compares) and
is slower than B1 on both inputs (+0.5 % / +1.2 %), and B1 is faster on `_data.md` but slower on README. A removed compare cannot slow a program down, so
these +-1 to 2 % are code-layout effects of the changed binaries, not the prologue. The direct cost is far below them: upstream goldmark's AST of the inputs
has 5836 / 3527 nodes (11672 / 7054 render calls, 3426 / 1306 text nodes), so at most about 20k / 10k predicted nil compares per op, i.e. roughly 10 us of
6.2 ms and 5 us of 3.7 ms (<= 0.2 %), below what this machine resolves.

**Semantics (for the decision).** Go can hand a nil to a non-null array parameter only through an entry it calls: an exported function or method called from
Go code, a func value that reaches Go, or an implementation of a Go interface method (the `Write` bridge calls `Write_` with `rt.Int8s(p)` of Go's `p`). Kotlin
callers never pass nil (ADR-0019 invariant, P-340 conversions at Go reads). "Unexported" is not the same as "Go cannot call it": every goktmark site above is
reachable from Go: the private render functions become `renderer.NodeRenderer` values, a public fun interface whose exported `Render(w, source []int8, ...)`
any Go caller (a `NodeRendererDecorator` gets `next`) can invoke with nil; the lambdas sit in an exported field (`RenderContext.RenderFunc`) or an exported
method's result; `Write_` is an exported method of the exported `util.BufWriter` and the `io.Writer` implementation. So B1 would be unsound as a rule, and a
sound narrowing (an escape analysis of func values into Go-visible places) would keep all 32 goktmark prologues anyway. Conversely, a plain exported function
(`fun f(b: ByteArray)` called by Go code) has no prologue today (P-346 does not treat it as a Go entry): that is the remaining gap in "exported functions keep
the guarantee", unrelated to this ticket's cost question.

**Recommendation: won't fix** (acceptance criterion 1): the gain is not measurable (direct cost <= 0.2 % by count, measured differences +-1 to 2 % and
non-monotone, 0 inline-budget flips, no allocation), and the only rule that would remove goktmark's prologues (drop them on unexported functions) is not
sound for references and lambdas that reach exported Go types. Keep P-346 as it is. Owner decision pending; on won't fix: CHANGELOG Won't fix entry
(P-383, 2026-12-19, "nil prologue of non-null array parameters of Go-callable functions kept: 8 inline-cost units, no budget flips, gain not measurable on
goktmark", documented in this ticket and ADR-0019 P-346 amendment).

## Parked (owner, 2026-12-19): suggestion and risks

**Suggestion: close as won't fix.** The prologue `if p == nil { p = []T{} }` sits only on functions Go code can call (references, escaping lambdas, Go interface implementations: P-346, P-325 varargs). On goktmark (32 sites) removing it gains nothing measurable: 8 inline-cost units per function, 0 inline-budget flips, 0 allocations (the empty slice is zero-size), throughput differences of +-1 to 2 % that are non-monotone (removing more was slower than removing less: code layout, not the compare), direct cost <= 0.2 % by call count. The only rule that would remove goktmark's prologues ("unexported functions") is unsound, so there is nothing cheap and correct to gain.

**Actual risks**
- *Of removing it (why not to):* Go code passes `nil` through a Go-callable entry (a `NodeRenderer` value built from a private `::renderText`, an exported lambda field, `io.Writer.Write`). Without the prologue the non-null Kotlin parameter holds `nil`; once the body stores it in a nullable place (`var last: ByteArray? = p`) or passes it to something that tests for null, Kotlin sees `null` for a non-null value: silently wrong (ADR-0019). Reads (`size`, indexing, iteration) behave like an empty array either way, which is why the bug would stay hidden until a null test.
- *Of keeping it (the cost):* 8 inline-cost units each. A Go-callable function with an inline cost between 73 and 80 is pushed over Go's budget of 80 and stops being inlined. goktmark has none; another project could, as a small, local slowdown that a profile shows. One compare per call, predicted.
- *Related gap, not this ticket:* a plain exported function (`fun f(b: ByteArray)` called by Go) has no prologue today: Q903 (before beta).

**To decide on revisit:** won't fix (CHANGELOG Won't fix entry as worded in the Measurement section) or a sound narrowing by an escape analysis of func values, which would still keep all 32 goktmark prologues.
