# P-389 · Research: closed-world `gokt build --prod` (static devirtualisation instead of / with PGO)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, owner idea 2026-12-19); name and shape of `--prod` decided before beta |
| Depends on | P-379 phase 1 (PGO gain on goktmark = upper bound), P-198d (library mode defines the open world) |
| Route | research (spike, numbers, ADR draft) |
| Spec | ADR-0002 (open classes are Go interfaces), ADR-0045 P-198 amendment (library compiled once, open world), P-377 / P-384 / P-386 (site assertions), `docs/research/2026-12-goktmark-cpu-profile.md`, memory "reflection hazard" |

## Goal
Numbers and an ADR draft for a whole-program build mode in which the compiler treats the program as closed and removes interface dispatch and type checks that the program can prove unnecessary.

## Idea
Every open / abstract / sealed class is a Go interface (ADR-0002), so every call on one is an interface call, even when the program has no subclass. In a closed world the backend knows the class hierarchy:
- an open class without a subclass in the program is final: call the struct method directly (Go can inline it again);
- an interface (Kotlin interface or open class) with exactly one implementation: direct call after one cheap check, or none where the static type proves it;
- a type test / cast whose outcome the hierarchy decides (sealed, single implementation): dropped or constant.
Sound, unlike PGO's guess: the facts come from the program; Go reflection cannot create types. Done in the backend on IR (one input: the closed set), not as an analysis over the generated Go (that has lost sealed / final / ownership).

Two modes fall out of P-198: dev = cached libraries, open world; prod = all sources together, closed world (+ optional Go PGO, P-379). Never closed: declarations exported to Go (`gokt export`, a Go consumer may implement them), Kotlin classes implementing Go interfaces (Go code may hold other implementations), anything a library build sees (P-198d).

## Scope
- in, step 1 (count, no codegen change): over goktmark, genki `app/`, gokt-realword: interface calls and type assertions / switches in the generated Go whose receiver type is an open class without a subclass, an interface with one implementation, or a sealed hierarchy with a decidable test; per kind, static count and (with a CPU profile of goktmark) the share of samples in them.
- in, step 2 (prototype, throwaway): direct calls for "open class without subclass" on goktmark; bench A B B A against the default build and against the PGO build of P-379 (and both combined).
- in, step 3: ADR draft: CLI / Gradle shape (`gokt build --prod`, a `gokt.yaml` key, Gradle task), what is closed, interaction with P-198 (no library cache in prod), debug info / `//line` unchanged, gate (goldens + goktmark in both modes).
- out: production implementation (tickets from the ADR).

## Acceptance criteria
- [ ] research note `docs/research/2026-12-closed-world-prod-build.md` with the counts (step 1) and the measured gain (step 2) next to the PGO gain of P-379
- [ ] ADR draft (Status Proposed) with the mode's name and shape; stop with a won't-fix recommendation if step 2 is under 3 % on goktmark and PGO does not reach it either
- [ ] the tree has no prototype code afterwards

## Notes
Benches only on a quiet machine (baloo and desktop processes fine; no agent building). The risk to manage in the ADR: bugs that only show in prod builds; both modes must share the lowerings, the closed set being the only extra input.
