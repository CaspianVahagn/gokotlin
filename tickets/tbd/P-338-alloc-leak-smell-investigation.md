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
