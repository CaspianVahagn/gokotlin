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
- [x] research note `docs/research/2026-12-closed-world-prod-build.md` with the counts (step 1) and the measured gain (step 2) next to the PGO gain of P-379
- [x] ADR draft (Status Proposed) with the mode's name and shape; stop with a won't-fix recommendation if step 2 is under 3 % on goktmark and PGO does not reach it either
- [x] the tree has no prototype code afterwards

## Notes
Benches only on a quiet machine (baloo and desktop processes fine; no agent building). The risk to manage in the ADR: bugs that only show in prod builds; both modes must share the lowerings, the closed set being the only extra input.

## Completion note (2026-12-19)

**Summary.** Step 1: a throwaway pass over the lowered IR of every compile (goktmark; genki library + `app/` joined; gokt-realword) classified the Go interface
calls and type assertions by the closed-world class hierarchy. Kind (a) (open / abstract class without a subclass): **0** sites in all three. Kind (b) (one
implementation): goktmark 155 calls (4.7 % / 5.8 % of the CPU samples flat on their lines, `_data.md` / README `-gfm`), genki 61. Kind (c) (decided tests,
one-implementation cast targets): goktmark 30 sites (0.1 to 0.5 %), genki 11 (3 of them sealed, decidable without a closed world). gokt-realword has no
Go-interface class at all. Step 2: throwaway kind (b) prototype on goktmark (150 of 155 sites as `recv.(*K).M()`, +196 inlined call sites), bench on an
idle machine (two sets, A B C D D C B A and 10 interleaved rounds): prototype **-1.4 to -2.2 %**, PGO (merged profile) **-3.1 to -7.2 %**, both **-6.4 to
-10.2 %**; parity 2142 runs, 0 differences (prototype and prototype + PGO). Step 3: ADR-0057 (Proposed): `gokt build --prod` / `prod:` in `gokt.yaml` /
`goktBuildProd`, what is closed and what never is, libraries compiled in library mode with the closed set as the only extra input (no cache in prod, no
return of the A path), PGO separate and combinable, `//line` unchanged, gate (dev/prod run comparison of every golden case, goktmark parity in both modes).
Recommendation: the stop rule does not force won't fix (PGO reaches 3 %), but the closed world alone is under the bar: do P-379 phase 2 (PGO, opt-in) with the
`--prod` name as the release build, defer the closed world.

**Deviations.** Step 2 prototyped kind (b) instead of kind (a): kind (a) has no site in goktmark (nor in genki or gokt-realword). Two Go constraints showed up
in the prototype (import cycles, unexported implementation types in another package); the prototype restricted to cycle-free packages and used three
hand-added aliases in the throwaway `gen/`, documented in the note.

**Findings.** Q990 (exported interface markers vs. a closed set), Q991 (nil receiver panic kind of a devirtualised call).

**Verification.** Research note `docs/research/2026-12-closed-world-prod-build.md` (raw outputs in `/tmp/p389-results/`, listed there); prototype `gen/`:
`gofmt -l` empty, `go vet ./gen/...` clean, `scripts/parity.sh` 0 differences; prototype code removed (`git status` shows only the note, ADR-0057, the ADR
index, `docs/open-questions.md` and this ticket's bookkeeping); `git status --short` and `HEAD` of goktmark, gokt-realword and genki identical before and after.
