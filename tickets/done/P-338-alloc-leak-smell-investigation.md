# P-338 · Investigation: unnecessary allocations, memory-leak patterns and Go smells in generated Go (goktmark, gokt-realword, genki, goldens)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | P-331 (input), P-332 (input) |
| Route | research |
| Spec | CLAUDE.md DoD 3, docs/research/ |

## Goal
A measured catalogue of the allocation and leak patterns gokotlin's generated Go has that hand-written Go does not, with a ticket per fixable pattern and a repeatable check.

## Scope
- in:
  - **Allocations:** `go build -gcflags='-m -m'` over goktmark / gokt-realword / genki `gen/` and the goldens: list every "escapes to heap" / "moved to heap" caused by a gokotlin construct (`rt.NotNil(any)`, `&rt.Pair`, closures for inline-able lambdas, `rt.Str`, boxing `*int` for `Int?`, `rt.Widen*` copies, `[]any` spreads) and count them; pprof alloc profiles (`-memprofile`) of the goktmark `-bench` run vs upstream goldmark, top allocation sites mapped back via `//line` to Kotlin.
  - **Leak patterns:** retention that Go code would not have: `view()` / sub-slices that keep a large source array alive, caches / maps in `rt` that never shrink, goroutines started by `rt` helpers (coroutines, `rt.NewGroup`, HTTP client) without a stop, `defer` in loops from lowerings, finalizer-free resources; a heap-growth check over N conversions (goktmark) / N requests (realworld) with `runtime.ReadMemStats` (stable `HeapInuse` after GC), and `leakTest` (P-249) for the compiler side.
  - **Smells:** run the `ohmygo audit` CLI of [boracomet/ohmyGO](https://github.com/boracomet/ohmyGO) (MIT; AST rules such as DEFER_IN_LOOP, BLANK_ERROR_DROP, ANY_DENSITY, CTX_BACKGROUND, GOROUTINE_NO_STOP, LOOPVAR_CAPTURE, PROD_PANIC) over the generated `gen/` trees, read-only: `go run github.com/boracomet/ohmyGO/cmd/ohmygo@<pinned version> audit --json --cwd <gen dir>`. **Do not** run `ohmygo install`, `hooks install`, `fix --apply`, `clean --apply` (they write into `~/.claude` / agent settings or caches). It has no allocation / escape rules, so it complements, not replaces, the two items above. Triage each hit: a real gokotlin smell, an intended pattern (`rt.Uncaught` panics, `_ = f()` for dropped errors per P-291), or noise.
- out: the fixes themselves (tickets from the findings).

## Deliverables
- `docs/research/2026-12-alloc-leak-smells.md` (new): method, table pattern → count per project → cause in the compiler → proposed fix / won't fix, heap-growth results.
- `scripts/gen-escape-report.sh` (new, optional): `-gcflags=-m` over a `gen/` dir, grouped by Kotlin `//line` source.
- follow-up tickets; won't-fix items into CHANGELOG.

## Acceptance criteria
- [ ] the research note with numbers for goktmark and gokt-realword at least; ohmyGO audit results triaged.
- [ ] a decision whether an escape / smell check becomes part of `goldenTest` (e.g. a budget of heap escapes per golden).

## Notes
Owner request 2026-12-15 after goktmark (allocs/op 3.7x upstream, MK-04/MK-22/MK-23). Benches and heap-growth runs only on an idle machine.

## Progress (static part)
- Date: 2026-12-17. Done without third-party tools and without benchmarks (machine busy): escape analysis, leak review of `rt/`, smell scan.
- New: `scripts/gen-escape-report.sh` (`-gcflags=-m=2`, grouped by construct, `--goldens`, `--sites`, `--raw`), `scripts/gen-smell-scan.go` (go/ast scan: DEFER_IN_LOOP, BLANK_ASSIGN, CTX_BACKGROUND, GO_STMT, PANIC, LOOPVAR_CAPTURE, ANY_TYPE), `docs/research/2026-12-alloc-leak-smells.md`.
- Result: goktmark 1424 gen escape sites (612 class instances, 403 slice / map / append, 104 closures), realworld 541, genki 2768 (stale gen), 490 goldens 17756. The constructs the ticket listed (`rt.NotNil`, `[]any` spreads, inline-able lambdas, `rt.Widen*`, `rt.Opt`) are not a cost in the real projects; `rt.NotNil` has 0 escapes in 118 uses. The only avoidable helper cost is `rt.Str` (`fmt.Sprint(*p)`); class instances and non-inline `Pair` results are the known P-332 / P-349 line. No leak found in `rt/` (small hygiene items only). Smells: nothing that costs memory.
- Decision (second acceptance criterion): no global escape budget in `goldenTest`; extend P-331's per-construct `.escape` pins and keep a per-project baseline (P-358).
- Follow-ups: P-356, P-357, P-358; Q845..3.
- **Still open (this ticket stays in `tbd/`):** the alloc profiles / allocs-per-op against upstream, the heap-growth run, `leakTest`, and the ohmyGO audit (owner approval needed). Commands: "Deferred" section of the research note.

- 2026-12-17 (owner): the ohmyGO audit is won't fix (CHANGELOG, Launcher / tooling); the remaining scope is the idle-machine part (benches, pprof, heap growth).

## Completion note
- Date: 2026-12-19
- Summary: idle-machine part done in the research note `docs/research/2026-12-alloc-leak-smells.md`, section "Idle-machine results (2026-12-19)" (tree compiler master 6aa5c1c3, Go 1.27.5, projects in temporary copies, untouched). (1) goktmark against goldmark v2.2.0 (`build/prof` harness, A B B A): allocs/op 10 828 vs 10 625 (1.02x) on `_data.md`, 5 903 vs 5 936 (0.99x) on the README `-gfm`; B/op 0.97x / 1.02x; ns/op 1.14x / 1.19x (the time gap is not memory). (2) Alloc profiles (`-memprofilerate=1`, `//line` to Kotlin): the top sites are the same AST constructors in both programs; the differences are the port's own `SegmentList` / `LinkLabelState.ToText`; no rt helper in the top 14. (3) Heap growth: goktmark 20 x 500 conversions per input and 20 x 100 with a new parser per conversion, HeapInuse flat after round 1, 2 goroutines; realworld both servers, 3 scenarios x 4 rounds x 8 s (~800 000 requests), HeapInuse flat after round 1, 7 goroutines. (4) `:compiler:driver:leakTest`: pass, 16 MB retained in every one of 8 rounds. Realworld run-time allocation: mallocs per request +41 % against the reference, bytes -3 % (`Scan` into `var t = Time()`: `&time.Time{}` + `**time.Time`, user code), p99 of `articles` / `article` about 2x the reference (unexplained, proposed as a follow-up).
- Deviations: the ohmyGO audit (item 5) was not run, won't fix (owner 2026-12-17, CHANGELOG). Projects were built in temporary copies under `/tmp/bench-work` (rt replaced by this tree's) instead of in place; the backups in `/tmp/bench-backup-*` were not needed.
- Findings added: none (no Q rows); two follow-up proposals in the scout report (Scan target of a bound Go struct, p99 tail of realworld), not ticketed here.
- Acceptance: research note with numbers for goktmark and gokt-realword, ohmyGO triage replaced by the `gen-smell-scan.go` result (static part); escape-budget decision made in the static part (no global budget, P-358).
- Verification: `/tmp/bench-results/` (item1-*, item2-top.txt, item3-*, leaktest-result.xml, rw-alloc.txt); `mise exec -- ./gradlew :compiler:driver:leakTest --rerun-tasks` pass.
