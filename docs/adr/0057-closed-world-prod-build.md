# 0057 · Closed-world `gokt build --prod`: static devirtualisation from the program's class hierarchy

## Status

Accepted (owner, 2026-12-19), as proposed by P-389: `--prod` is the name of the release build; its first version (P-379 phase 2) only applies
the project's Go PGO profile. The closed world (kind (b), later kind (c)) is designed here but not built: it is added under the same switch when a
CPU-bound program needs the 1 to 3.6 points it adds on top of PGO (parked ticket P-401 in `tickets/revisit_refine/`).

Kind (b) implemented in P-401 (2026-12-19), see "Implemented" below; rule 2 dropped (owner 2026-12-20, Q1030), see "Amendment: rule 2 dropped"; kind (c) is a follow-up.

## Amendment (owner, 2026-12-19, P-401 reopened)

P-401 starts after the release being prepared. v1 narrows "Libraries": a type declared in a library compile is never closed (rule 6), so library
compiles get no closed-set input and the P-198 cache path is unchanged; the closed set comes from the program (and tests / fixtures in a `--prod`
test build). Sound because a library cannot implement a program's interface. `prod: devirtualize` defaults to true. The dev/prod golden comparison is
a separate task `goldenProdTest` (in `check` and the batch gate, not in `goldenTest`).

## Implemented (P-401, 2026-12-19)

Kind (b) is implemented in P-401 under the amendment above: the closed set comes from the lowered IR of the program's compile (`gokotlin.backend.ClosedWorld`, computed in
the driver after the lowerings), the call is `recv.(*K).M(args)` (`ClassCodegen.closedReceiver`), and `goldenProdTest` is the gate. Details that the decision left open:
- **Nil receiver (Q991):** the plain assertion on a nil interface panics with Go's `TypeAssertionError` (`... is nil, not *K`); `rt` converts that one text to the
  `NullPointerException` of a nil dereference, with its message, so a Kotlin `catch`, `rt.Uncaught` and the trace see what the interface call gave (the
  decision asked for the runtime nil-dereference panic itself; only Go code that recovers the panic on its own sees the other text). A typed nil `*K` passes the
  assertion and the method runs on it, as through the interface; a value of another type is a `ClassCastException`, never a silent wrong call. The review of
  P-401 measured the first form, a generic `rt.Only[*K](x)` that dereferenced nil itself: its GC-shape instance converts to `any`, tests nil and compares against a
  dictionary entry at every call (cost 29 for the inliner), which ate the gain (goktmark: +0.7 / -0.1 % alone, +1.3 / +3.1 % with PGO); the plain assertion is one
  compare of the itab word against a constant and repeated assertions of a value are merged. Go leaves the order of a type assertion against the calls of the
  arguments open, and the interface call checked the receiver after them: a site is direct only when every argument is inert (no call, receive, index, slice,
  assertion, division, shift, `==` / `!=`, or conversion to an array or pointer). Hoisting other arguments into temporaries was measured as an upper bound
  (dropping the check): 15 more goktmark sites, 1 of them warm, no measurable change; not built.
- **Nameable `K`:** a final, non-generic, non-inner, non-value class or a non-companion object, declared in a main source (not a test source or fixture, which main
  code cannot name), not local or anonymous, not in a `@file:GoBuild` file. A type whose one implementation is not nameable keeps its calls. The SAM func type is
  counted as an implementation but never called directly (a `fun interface` with a SAM conversion is not closed).
- **More never-closed types:** a subtype of `Throwable`; an inner class; a type declared or implemented in a `@file:GoBuild` file (each selection sees other
  implementations, and the file of a call may be emitted by another selection).
- **Package graph:** `K` in the caller's package, or in the package of the receiver's class (the caller holds a value of it, so it reaches the package already);
  any other package is skipped. An unexported `K` of the class's package is named through an exported alias declared after its type, only when a call uses it, with a
  name no package-level name of the build takes (`BlockReaderImpl_`); not in a compile of several `@GoBuild` selections.
- **Q990** stays a stated hazard (like reflection): hand-written Go of the module that implements a Kotlin interface is not seen; such a project sets
  `prod.devirtualize: false`. Kind (c) is a follow-up.
- **Rule 2:** dropped after the review measurement, see the next section.

## Amendment: rule 2 dropped (owner, 2026-12-20, Q1030)

goktmark's hottest one-implementation calls are those of `text.BlockReader` (14 sites in `parseBlock`), which extends `go.io.RuneReader` through `text.Reader`:
rule 2 kept them virtual. The hazard rule 2 named (Go code of the module implementing the interface, Q990) is the same for every exported Kotlin interface,
whose marker is exported since P-354 (`docs/dialect.md` documents a Go type implementing a Kotlin interface), so the rule only narrowed it to types that look made
for Go. Decision: a Go supertype no longer keeps a type open; Q990 is the one stated hazard, `prod.devirtualize: false` the opt-out, the default stays on.
A call of the Go method itself (`l.string()` of `interface Label : fmt.Stringer`) stays an interface call (it is the Go stub's method, skip `GO_METHOD`), and Go
code that holds the value as the Go interface calls through its own interface as before (golden `prod_exclusions`).

Measured in the P-401 review (goktmark, interleaved rounds, a fresh process per run, paired medians against `--prod` without the closed world, `-bench 400
_data.md` / `-gfm -bench 600 README.md`; PGO: one profile of the build without the closed world, both inputs merged, for every PGO build):

| build | alone | on top of the same PGO profile |
|---|--:|--:|
| `rt.Only[*K](x)`, rule 2 kept (the first form) | +0.7 / -0.1 % | +1.3 / +3.1 % |
| `x.(*K)`, rule 2 kept | -0.7 / -2.7 % | -1.8 / +1.6 % |
| `x.(*K)`, rule 2 dropped (this amendment) | -2.1 / -2.0 % (a second run of 16 rounds: -2.1 / -4.2 %) | -3.8 / -3.0 % |

Against a plain build the last row with PGO is -6.3 / -10.5 % (the P-389 prototype: -6.9 / -10.2 %). Parity 2148 inputs / 0 differences for both `x.(*K)`
builds. goktmark: 125 direct calls (113 with rule 2).

## Date

2026-12-19

## Context

Every open, abstract or sealed class and every Kotlin interface is a Go interface (ADR-0002), so every call on one is a Go interface call, also when
the program has a single implementation; Go's inliner cannot see through it. Go PGO (P-379) recovers part of that with a profile: a guarded direct call
at hot sites. A whole-program build knows the class hierarchy instead, and the facts are sound: Go code cannot create a Kotlin class at run time
(reflection is a stated hazard, no reflection in generated Go), so the implementations of a Kotlin interface are the Kotlin classes of the build, except
where Go is given the type (exports, Kotlin types with a Go supertype). P-198 made the library build open by design: library mode treats everything a
program can reach as reachable from Go (ADR-0045, P-198d rule 7) and compiles the library without the program (P-198e cache).

Measured in P-389 (`docs/research/2026-12-closed-world-prod-build.md`; goktmark, genki library + `app/`, gokt-realword, lowered IR of each compile):

| kind | what the closed world decides | goktmark | genki | realword |
|---|---|--:|--:|--:|
| (a) | open / abstract class without a subclass: final | 0 calls | 0 | 0 |
| (b) | interface or abstract class with one implementation `K`: direct call on `K` | 155 calls (4.7 / 5.8 % of the CPU samples on their lines) | 61 | 0 |
| (c) | type test or cast decided by the hierarchy, or a concrete assertion for a one-implementation target | 30 sites (0.1 to 0.5 %) | 11 | 0 |

gokt-realword has no Go-interface class at all; genki is not CPU-bound. A throwaway prototype of kind (b) on goktmark (150 of 155 sites, `recv.(*K).M()`;
196 more inlined call sites; binary +0.1 %; parity 2142 runs, 0 differences) against PGO with a merged profile, idle machine, two bench sets:

| goktmark ms/op change | `_data.md` | README `-gfm` |
|---|--:|--:|
| closed world, kind (b) | -1.4 .. -1.7 % | -1.7 .. -2.2 % |
| PGO | -3.1 .. -4.3 % | -6.6 .. -7.2 % |
| both | -6.4 .. -6.9 % | -8.2 .. -10.2 % |

P-389's stop rule (won't fix if the prototype is under 3 % and PGO does not reach 3 % either) does not apply: the prototype is under 3 %, PGO is above.
The two stack (PGO devirtualises 61 calls on the default build, 32 on the prototype, and spends the freed budget elsewhere).

## Decision (proposed)

### Shape

- **`gokt build --prod`** (also `gokt run --prod`; `gokt test --prod` closes over main + tests + fixtures, see below). `gokt.yaml`:

  ```yaml
  prod:
    pgo: profiles/cpu.pgo       # P-379 phase 2; read by --prod only (no top-level pgo key: a plain build takes --pgo=<file>)
    devirtualize: true          # the closed world (this ADR); default true once implemented
  ```

  Gradle: task `goktBuildProd` (same inputs as `goktBuild` plus the mode; the plugin's up-to-date key includes the mode and the profile bytes).
- `--prod` writes the normal `gen/` (the Go import paths are `<module>/gen/...`, a second directory would be a second copy of every package). The mode is
  part of the build digest (`build/gokt/last-build`), so a dev build after a prod build is not "up to date". `gen/` stays deterministic per mode.
- First version (with P-379 phase 2): `--prod` = the project's profile copied to `gen/cmd/<app>/default.pgo`. The closed world is added later under the same switch.

### What is closed, what never is

Closed: the Kotlin classes and interfaces of the program and of every library compiled for it (`path:` and `module:`), plus the test sources and fixtures
in a `--prod` test build. A class counts as an implementation when it is concrete (not abstract, not an interface) and has the type among its supertypes;
a `fun interface` that a lambda is SAM-converted to has its func type as one more implementation.

Never closed (the type keeps every interface call and assertion as in dev):
1. Go types and Go interfaces (binding stubs): Go code may hold any implementation.
2. ~~A Kotlin interface or open class with a Go interface among its supertypes~~ (dropped, owner 2026-12-20, Q1030, see "Amendment: rule 2 dropped"): a value
   of a Kotlin interface carries its marker method, so a Go interface among the supertypes adds no implementer that the program does not declare; the one
   implementer the closed world cannot see is hand-written Go of the module (Q990), and that holds for every exported Kotlin interface alike.
3. Declarations exported to Go: `gokt export` and `--export-check` builds are never prod (`--prod` with them is a usage error).
4. Library mode (P-198d): a library compiled for the cache is the open world; see "Libraries" for prod.
5. Generic classes and interfaces (dictionaries, star projections and the erased `XAny` interface make the Go type of an implementation depend on the use).

### What prod changes in the Go

Only expressions; every Go type, signature, struct layout and name is the same in both modes (no representation change, so a prod build cannot break
code that compiles in dev for type reasons):
- kind (b): a call on a receiver whose static class has exactly one implementation `K` is a call on `K`. `K` must be importable from the call site
  without a new import edge (K in the caller's package or the interface's package; the prototype hit a Go import cycle otherwise), and nameable there (an
  unexported `K` of another package gets a generated helper in `K`'s package). The conversion must fail on a nil receiver as the interface call did
  (a nil-dereference panic, gokotlin's NullPointerException), not with Go's `TypeAssertionError` of a plain `x.(*K)` (Q991).
- kind (c): a test the hierarchy decides is `x != nil` / `false` (the operand is still evaluated when it is a call), a cast to a one-implementation target
  is the concrete assertion, the last `is` of a `when` chain that the earlier branches decide is the `default` of the type switch.
- kind (a) (make an open class final) is a representation change and found no site in the three projects: not in the first version.

### Libraries (P-198 cache)

Prod reads no library cache entry and writes none (as the ticket asks: no cache in prod) but keeps B''s one compile path: each library is compiled in
library mode **with the closed set as an extra input**, after the program's frontend has run against the headers (the headers do not depend on the closed
set and may come from the cache). The closed set is the only extra input of a prod compile: per Go-interface type of the build, its implementations
(Kotlin FQ name, Go package, Go name, exported or not), collected from the lowered IR of the program and from every library compile (which records its own
classes, private ones included). Compiling all sources in one compile (the old A path) is not brought back (ADR-0045: one path).

### PGO (P-379)

Separate and combinable: `prod.pgo` / `--pgo=<file|off>` work in dev and prod builds. The profile should be taken from a prod build; a dev profile also
matches (`//line` positions and function names are the same), it only lists interface calls that prod already made direct.

### Debug info

`//line` unchanged: no statement is added, a rewritten call or test keeps its position. `--prod --debug` is allowed (absolute `//line` paths). Stepping
in Delve is the same; stack traces may show more inlined frames.

### Gate

- Golden runner: every golden case is also built with `--prod` and its run output compared with the dev run (behavioural equivalence); a few `prod_*`
  cases pin the prod Go text (one implementation, SAM func type, unexported `K` in another package, import-cycle refusal, nil receiver, the exclusions 1 to 5).
- Sample projects in the batch gate: goktmark built in both modes, `scripts/parity.sh` 0 differences for each.
- Unit tests of the closed-set computation (exclusions, tests adding an implementation, SAM conversions, local and anonymous classes).

### Risk: prod-only bugs

Both modes share every lowering, the naming and the type mapping; the difference is a set (the closed set) and a few printing decisions in
`ClassCodegen` / `IrToGo` that read it. A wrong closed set (a missed implementation) would be a silent miscompile, so the set is computed from the lowered
IR of every compile of the build, never from a cache or a source scan, and a type whose implementations the build cannot know is in the "never closed" list.
The golden runner's dev/prod comparison and goktmark's parity in both modes are the safety net.

## Consequences

- If accepted as recommended: P-379 phase 2 gets the `--prod` / `prod:` shape (profile only); `docs/dialect.md` and the docs site describe `--prod` as the
  release build. The closed world becomes a ticket for later (below), not part of 0.x.
- If the closed world is built: one more input in library mode, a second run of every golden case, goktmark parity twice in the gate, and a class of bugs
  that only prod builds show.

Suggested tickets (not created): (1) P-379 phase 2 with the `--prod` / `prod:` shape above; (2) closed-world kind (b) under `--prod` (closed set, helper
for unexported `K`, import-graph check, nil semantics, golden dev/prod comparison); (3) kind (c) decided tests (small, after (2)).

## Alternatives rejected

- **Analysis over the generated Go** (e.g. a Go-side devirtualiser): the Go has lost sealed / final / the closed set, and the import graph rules are easier
  on IR.
- **Make an open class without a subclass final in prod (kind (a)):** changes Go types and signatures between modes (prod-only type errors possible) and
  found no site.
- **Interfaces with two implementations as a type switch:** goktmark's `text.Reader` (356 sites) would qualify, but which branch is hot is what a profile
  knows; PGO does exactly this with the profile.
- **All sources in one compile for prod:** brings back the A path that P-198e removed (two compile paths, two namings).
- **Always closed (no mode):** library mode and dev builds with the cache are open by design (P-198d), and a dev build must not depend on the whole program.
