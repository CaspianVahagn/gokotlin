# P-255 · Less work for the Kotlin frontend: pruned stubs, no checkers on stubs and stdlib

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory (owner 2026-12-12) |
| Depends on | P-253 |
| Route | parked (owner review), then research spike + major per part |
| Spec | docs/research/2026-12-compiler-cost-and-bootstrap.md ("What the frontend reads": genki 103 k lines of stubs for 14 k lines of code); ADR-0032 (options C and "skip checkers"); ADR-0001 (Kotlin internals list); P-198 (library analysed once) |

> **Parked (owner 2026-12-13): larger than one ticket, the owner reviews the proposal below and decides later.** Do not start any part before that decision.
>
> Owner concern (2026-12-12): "No code completion would be possible for unstubbed or future use of a Go library." Whatever is pruned must never shrink what the IDE offers.

## Proposal for the owner review (2026-12-13)

The ticket has two independent parts of different risk; if accepted it splits into two tickets.

**P-255a: no FIR checkers on stubs and stdlib (spike first).**
- Touches neither what is bound nor what the IDE sees: the full stubs are still resolved, only the checkers (a second pass over the same files) skip stub and stdlib files.
- Measured so far: checkers are 19 % of the frontend time over *all* files; the share of stub and stdlib files is unknown. Step 1 measures it (hello, an e2e app, genki root and `app/`, cold and warm in `gokt serve`, wall, CPU, live heap).
- Cost: a new Kotlin compiler internal in `frontend-bridge` (how a file is excluded from the checker pass), so an ADR-0001 amendment if kept; dropped with the measurement if the gain is small.
- Risk: a checker that reports an error inside a stub is no longer reported. Stubs are generated, so such an error is a stub-generator bug; the goldens with a stub error (if any) show it.

**P-255b: pruned compile stubs, full IDE stubs, fallback to the full set.**
- Prunes `build/gokt/compile-stubs` only; the IDE keeps the full `build/gokt/bindings` (`GoktSyncRunner` source root), so completion for unstubbed or future use is unchanged.
- Per package, not per declaration: keep every package a source imports, plus the packages reached through the signatures and supertypes of those packages' declarations (closure); drop only transitive packages nothing reaches. Coarse but hard to get wrong; per-declaration pruning stays out.
- Fallback for equal diagnostics: when the analysis with the pruned set reports an error that involves a `go.*` package (unresolved reference into it, a type mismatch naming one of its types), analyse again with the full set and report that result. The user always sees what an unpruned build reports; only a failing build pays twice.
- Inputs of the decision: the pruned package set comes from FIR/the bound package graph (memory "tree, not text"), never from text scans; the set is part of the build digest and the stub cache key.
- Expected gain is unknown: `--bind-transitive 0` (18.0 s -> 11.9 s on genki root) was a build that stopped with type errors, so it is an upper bound, not a measurement. Step 1 measures the pruned set on genki with the fallback disabled.

**Order if accepted:** P-255a spike on a quiet machine (no agents running), then the ADR-0001 decision; P-255b afterwards, with its own measurement before the production change. Size: a measured with ADR (a), L (b).

**Open for the owner:** (1) accept the split; (2) is the fallback (second analysis on a failing build) acceptable, or must the pruning be exact; (3) does `bind.extra` (packages bound for future use) stay in the compile set or only in the IDE set.

## Goal
The frontend analyses less than today for the same output, which makes builds faster and the heap smaller: stubs carry only what the sources can reach, and the FIR checkers run on the user's files only.

## Scope
- in: (a) **pruned stubs**: from the sources' imports, keep the declarations they name plus the closure of the types in those declarations' signatures and supertypes (a transitive package is bound whole today); diagnostics for a name the pruning dropped must stay the same as for a name that does not exist (or the pruning must be exact). (b) **checkers spike**: skip the FIR checkers for stub and stdlib files (19 % of a build's frontend time measured on all files together); needs `frontend-bridge` internals: measure the gain first, then an ADR-0001 amendment if kept. Measure wall time and live heap for both on hello, an e2e app and genki.
- out: pre-analysed stdlib / stubs as metadata (ADR-0032 option C), library analysed once (P-198), native image (postponed).

## Acceptance criteria
- [ ] numbers before / after (wall, CPU, live heap) in the completion note and the research note
- [ ] `gen/` byte-identical and the same diagnostics for every golden, e2e app and genki; a golden or e2e case with an error in user code that names a Go type keeps its message
- [ ] a decision on (b) recorded (kept with ADR-0001 amendment, or dropped with the measurement)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Indication only: genki root with `--bind-transitive 0` (fewer stub packages; the build then fails after the frontend) took 11.9 s instead of 18.0 s.

## New measurement (2026-12-26, before 0.20.0-alpha)
The stdlib grew from 1955 to 3113 functions (9.4 k to 15.2 k lines) since 0.19.0-alpha, and every build analyses and lowers all of it. Cold `gokt-jvm build` after an edit, median of 3, with the start-up cache:

| Project | 0.19.0-alpha | 63fb4996 | |
|---|---|---|---|
| hello | 3.8 s | 5.1 s | +34 % |
| goktmark | 10.4 s | 12.0 s | +15 % |
| genki | 14.7 s | 16.4 s | +12 % |

Without the cache (`GOKT_AOT=off`) hello takes 6.6 s and 8.8 s. JFR samples of the main thread, hello, without the cache (0.19.0 / now): checkers 650 / 920 ms, gokotlin lowerings 397 / 823 ms, FIR resolve 443 / 677 ms, fir2ir 340 / 487 ms, raw FIR 300 / 397 ms, the rest (class loading, JIT warm-up, files) more in proportion. The checkers run over the stdlib although it is checked when `gokt` itself is built, and the lowerings run over functions the program does not use.

**P-255a is done for the stdlib (2026-12-26, `tickets/done/P-255a-no-checkers-on-the-stdlib.md`):** 0.7 to 1.0 s less per build. The stubs keep the checkers. What is left of the growth is the analysis and lowering of stdlib functions that a program does not use.
