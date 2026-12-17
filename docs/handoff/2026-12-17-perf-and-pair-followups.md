# Handoff 2026-12-17: Pair follow-ups (P-366, P-363) and P-368 perf tickets (P-369..P-373), stopped mid-work

Owner stopped both agents on request. Neither ticket set is finished, reviewed, or merged. Master is at 16e6c4ff, the base of both tree copies; it is clean, with goldenTest 612/612.

## State of master

- Release v0.11.0-alpha is out. After it, on master:
  - P-365 (`ByteBuilder?`) and P-367 (SCREAMING_CASE names) are committed;
  - P-368 is done: research note `docs/research/2026-12-goktmark-cpu-profile.md`, and tickets P-369..P-374.
- Sample projects are on v0.11.0-alpha and committed: goktmark 06492ac (GM-09), gokt-realword 913c87b, genki 71601aa.
- Benches were run on an idle machine (load 1.5):

  | Project | Measure | gokotlin / Go |
  |---|---|---:|
  | gokt-realword | articles rps | 0.96 |
  | gokt-realword | article rps | 0.98 |
  | gokt-realword | login rps | 1.19 |
  | goktmark | `_data.md` MB/s | 0.81 |
  | goktmark | README `-gfm` MB/s | 0.73 |

  goktmark's allocations equal upstream's: 10828 vs 10625 allocs/op on `_data.md`, 5903 vs 5936 on README `-gfm`.
- Q numbers: Q866/Q867 are used on master. The tree copies use Q868/Q869 (P-366 copy) and Q880+ (P-369 copy). Next free on master after merging both: **Q870** (skip Q880.. if the P-369 copy used them).
- Ticket numbers: next free is **P-375**.

## Tree copy 1: `/home/caspian/development/kotlin/gokotlin-P366` (implementation-major: P-366, then P-363)

Backup of the uncommitted work: `/home/caspian/development/kotlin/gokotlin-P366-wip.patch`, a `git diff HEAD` including new files, applicable to 16e6c4ff.

**Changed:**
- Backend: `PairResults.kt`, `IrToGo.kt`, `Origins.kt`, `codegen/{ClassCodegen,GoThrows,GoTidy,ScopeClashes}.kt` and `lower/GoMultiResultLowering.kt`.
- goast: `Nodes.kt` and `Printer.kt`, plus `PrinterTest`.
- rt: `gocall.go` and its test.
- Interop: `tests/interop/export_errors` (the `@Throws` signature for P-363).
- Docs: `CHANGELOG.md`, `docs/dialect.md`, ADR-0055 (the agent was writing the ADR-0055 text when stopped) and `docs/open-questions.md` (Q868, Q869).
- Goldens: new `pair_results_destructure_forms/` (P-366) and `pair_results_throws/` (P-363); changed `pair_results`.

**Not done:**
- Ticket bookkeeping: both tickets are still in `tickets/tbd/`, with no completion notes and no README ticks.
- The full goldenTest, interop, `launcherSync` and rt tests have not been confirmed.

**Resume:**
1. Start a new implementation-major in the same copy, with the original brief: the tickets, the rules in CLAUDE.md, Q868+ for its rows, and no commit.
2. Tell it the work is partly done. It should first read `git diff HEAD`, then run `goldenTest -Pcase=pair_results_destructure_forms` and `-Pcase=pair_results_throws`, finish the ADR-0055 text, run the full verification and do the bookkeeping.
3. Check the `.out` files of both new goldens against Kotlin semantics. The agent may have generated them; they must not be copied from the new compiler's output alone.

## Tree copy 2: `/home/caspian/development/kotlin/gokotlin-P369` (implementation-scout: P-372, P-371, P-369, P-370, P-373, in that order)

Backup: `/home/caspian/development/kotlin/gokotlin-P369-wip.patch`.

**Changed:**
- rt: `cast.go`, `gocall.go`, `iface.go`, `null.go`, `opt.go` and tests.
- Backend: `IrToGo.kt` and `codegen/GoInterfaces.kt`.
- About 45 goldens' `.go` changed, which is expected: the new `rt.Must`, `NotNil` and cast forms.
- New goldens: `go_must_inlined` (P-372), `cast_inline` (P-369), `smart_cast_if_else` (P-370) and `go_bridge_catch` (P-373). The agent was writing the P-373 bridge golden when stopped: a RuneReader with two values plus an error, a Writer that throws, a Closer, and a parameter named `err`.
- P-371 has no golden of its own named in the tree; check whether it is covered elsewhere (`rt/null.go` changed) or not yet done.

**Not done:**
- P-373 is mid-way. No ticket was moved to `tickets/done/` and no CHANGELOG entries were written.
- The full goldenTest, e2e, interop and `rt -race` runs have not been confirmed.

**Resume:**
1. Start a new implementation-scout in the same copy with the original brief:
   - semantics first: no `.out` change; the CCE message, NPE and bridge-exception paths are unchanged;
   - restrict fast paths to the types where they are safe;
   - no timing benchmarks; prove gains with `-gcflags=-m=2` inline costs and allocs;
   - Q880+ for its rows.
2. Tell it to determine per ticket what is finished (golden passes, criteria met), finish P-373, verify P-371, then run the full verification and do the bookkeeping.
3. Review closely:
   - every place a helper call became a raw `x.(T)` or `x == nil`: a typed nil, an `rt.Opt`, or a value that may be a nil slice or map (ADR-0019) must keep the helper;
   - the CCE message text in `casts_cce`.

## After both are merged

1. Run goldenTest per ticket and commit per ticket.
2. Run the full gate from `docs/release.md` step 1, plus the goktmark build with the tree compiler (memory: `sample-projects-in-gate`; goktmark pins a released rt, so use a `-modfile` with a replace to the tree's rt if rt helpers changed).
3. Do the docs-site pass for P-365, P-367, P-366, P-363 and P-369..P-373 where they are user-visible: `guide/data-classes.mdx` (Pair results), `interop/export-to-go.mdx` (the `@Throws` signature), and the names table. Then run `examples.mjs --check` (regenerate with `--jobs 1` after `:cli:installDist`), `pnpm run publish`, and commit both repos.
4. On an idle machine, re-run goktmark's `scripts/bench.sh` against a goktmark built with the tree compiler to measure the P-369..P-373 gain. The P-368 note expects about 8-11 % of CPU. Then P-374: measure it by hand first, and close it as won't fix if there is no gain.

## Other open items (owner or idle machine)

- P-374, measure-first. P-268 (design or won't fix).
- P-310 phase 2 (ADR decisions), P-350 (depends on P-310), P-338 benches, P-198a.
- Q853 (gokt-realword's rt pin).
- P-255, P-311, P-136, S8-16, P-89, P-95.
- Q865: goktmark allocs are measured (GM-09), so it can be closed with the GM-09 numbers.
- The P-368 note lists two owner decisions:
  - fixed-size arrays (`[256]bool` lookup tables);
  - the non-null `ByteArray` parameter prologue.
