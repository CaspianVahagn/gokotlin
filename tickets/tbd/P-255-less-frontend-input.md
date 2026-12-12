# P-255 · Less work for the Kotlin frontend: pruned stubs, no checkers on stubs and stdlib

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory (owner 2026-12-12) |
| Depends on | P-253 |
| Route | research spike, then major |
| Spec | docs/research/2026-12-compiler-cost-and-bootstrap.md ("What the frontend reads": genki 103 k lines of stubs for 14 k lines of code); ADR-0032 (options C and "skip checkers"); ADR-0001 (Kotlin internals list); P-198 (library analysed once) |

> **On hold: needs an owner discussion first (owner 2026-12-12).** "No code completion would be possible for unstubbed or future use of a Go library." Whatever is pruned must never shrink what the IDE offers. Starting point for the discussion: the IDE reads the full set in `build/gokt/bindings` (source root, `GoktSyncRunner`), the compiler reads `build/gokt/compile-stubs` (P-173): pruning could apply to the compile set only, the IDE keeping every declaration of every bound package. Open points: the error for a Go name that exists but was pruned must equal the IDE's view (the IDE sees it, so the compiler must either keep it or re-add it on demand, e.g. a second pass when resolution fails on a bound package); `bind.extra` / transitive packages for future use stay fully bound for the IDE; does (b) "no checkers on stubs" alone give enough without touching what is bound.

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
