# Research: does a header form of a gokotlin library remove its cost from a consumer's build? (P-198 spike, 2026-12-11)

Input for the ADR-0045 amendment of P-198. Owner decision 2026-12-11: before choosing between B (call the library's own Go module) and B' (keep the `gen/` layout, copy the library's Go generated once), measure whether a **header form** of a library removes the library's frontend cost from a consumer's build. Nothing here is production code; the throwaway prototype is listed at the end.

## Result in short

- **The header works.** A header of genki's library (72 files, 9 150 -> 3 948 lines), written from the library's FIR at the end of the library's own analysis, is accepted by the frontend of `app/` **without an error**; only the consumer-side Go generation for header declarations is missing (the production work).
- **Frontend saving, cold** (one JVM per build, as P-183): `FrontendBridge.analyze` of `app/` goes from **14.6 s to 13.2 s** with the header (paired median of 5 rounds: **-2.5 s, -17 %**), and to **12.9 s (-3.4 s, -23 %)** when the program also binds only the Go packages that it and the header still import (86 instead of 100 stub packages). The floor (one `fun main() {}`, the same 100 stub packages) is 11.5 s: the header removes almost everything that the library adds to the frontend.
- **Whole build, cold:** with the library's backend share (about 1.3 s of lowerings, IrToGo and gofmt), a header-based build of `app/` would be **about 4 s faster (3.5 to 4.7 s) out of a 26.5 s median, 13 to 17 %**. **Warm** (6 compiles in one JVM, the Gradle worker case) the library's whole share is **about 1 s of a 5 s compile** and the frontend part is inside the noise.
- P-183's "the library's own code is about 8 s" was high: with everything else equal (same bindings, same go.mod completion), program and library together add **5 s** (paired wall median) to an empty program's build.
- **A larger, cheaper target turned up:** before the compile starts, the binding step resolves `go.*` names with **107 `go` processes run one after the other** (50 per-name `go list` probes and 40 `go list -e <module>/...` listings of the same 5 modules), **about 7 s of every cold build of `app/`**, header or not.
- **Recommendation: stay on A now; when a library's share justifies it, B' (not B); first remove the 7 s of name resolution.** Details below.

## Method

```mermaid
flowchart LR
  L["genki library (72 files, 9.1 k lines)<br/>gokt build of the library"] -- "FIR of the analysed files<br/>(HeaderSpike, throwaway)" --> H["header .kt (72 files, 3.9 k lines)<br/>signatures, inline bodies, defaults,<br/>inferred types written out"]
  H --> C["gokt build of app/ (9 files, 2 k lines)<br/>header analysed like the binding stubs:<br/>no Go generated for it"]
  S["app/ + library sources<br/>(today, ADR-0045 A)"] --> C2["gokt build of app/"]
```

- **Project.** genki (`/home/caspian/development/gokotlin/genki`, copied to `/tmp/p198/genki`, the original untouched): the library is the repo root (72 files, 9 150 lines, 8 146 non-blank), `app/` the program (9 files, 1 957 lines) with `dependencies: - path: ..`. The program binds 100 Go packages (101 960 lines of stubs). Go module cache and binding cache warm (workspace cache of P-183).
- **Header.** Produced from the library's own analysis: after `buildResolveAndCheckFirViaLightTree` of the library's `gokt build`, a throwaway `HeaderSpike` walks the FIR of every file (what to keep, the resolved type of a declaration without a written type, whether a non-public class extends a sealed type) and cuts the PSI of the same text (the ranges). Rules: `private` and non-`@PublishedApi` `internal` declarations dropped (a non-public subclass of a sealed type would be kept); bodies of non-`inline` functions, property initialisers, delegates, custom accessors, `init` blocks and secondary constructor bodies removed; an interface member with a body keeps `= TODO()` so it stays non-abstract; `inline` functions and accessors, `const val`, default argument expressions, primary constructors, supertypes, enum entries, annotations (`@GoName`, `@GoTags`) kept; an implicit return / property type is written out from FIR (`renderReadableWithFqNames`); then imports that no name of the header uses are dropped (`header-pruned`). Each file gets the `@file:Suppress` of the binding stubs plus `NON_MEMBER_FUNCTION_NO_BODY`. genki's numbers: 194 declarations dropped, 542 bodies and initialisers removed, 2 `inline` bodies kept, 16 inferred types written, 370 imports pruned; 9 150 -> 3 948 lines (2 379 non-blank).
- **Consumer side.** `GOKT_SPIKE_HEADER=<dir>` drops the library sources from the program's compile and passes the header files as stub sources (analysed with the program, no Go generated for them). The frontend accepted the header **without an error** in both variants. The backend then stops with 480 `unsupported` diagnostics (calls, types and constructors of library declarations "outside of user code"): the consumer-side codegen is the production work below, so the spike measures the frontend and estimates the backend.
- **Scenarios** (cold `gokt-jvm build --no-cache` in `app/`, one JVM per build as in P-183, interleaved, 5 rounds, median):
  - **A**: today (program + library sources, ADR-0045 A).
  - **H**: program + header, the same 100 stub packages.
  - **HP**: program + header with pruned imports, and only the Go packages that the program and the header import bound (86 packages, 86 576 lines of stubs).
  - **E**: the floor: one `fun main() {}` with A's 100 stub packages (JVM, stdlib, stubs).
- **Timers** (throwaway): wall time of the process; inside it, wall and **thread CPU** time of `FrontendBridge.analyze` (FIR resolve + checkers + Fir2Ir), the lowerings, `IrToGo.generate`, print + gofmt + write; JVM uptime at the phase marks of `Gokt.build`. A warm series compiles 6 times in one JVM (`GOKT_SPIKE_REPEAT=6`; the binding is done once).
- **Noise.** The machine ran another full gate and agents the whole time (load average 5 to 16 on 16 cores). Wall times scatter by several seconds between rounds; the thread CPU time of the compile thread is the steadier measure and is given next to the wall time. A first series of 5 rounds (wall only) is in the appendix and points the same way.

## Numbers

Cold, one JVM per build, 5 interleaved rounds, medians (seconds; CPU = thread CPU time of the compiling thread):

| Scenario | process wall | before the compile (binding) | analyze wall | analyze CPU | lowerings CPU | IrToGo CPU | print + gofmt |
|---|---|---|---|---|---|---|---|
| **A** today (program + library sources) | 26.5 | 8.0 | 14.6 | 13.9 | 1.01 | 0.97 | 0.39 |
| **H** program + header | (24.3) (a) | 8.9 | 13.2 | 12.4 | 0.83 | (0.33) (a) | n/a (a) |
| **HP** program + pruned header, program + header stubs only | (23.6) (a) | 8.1 (b) | 12.9 | 12.2 | 0.82 | (0.35) (a) | n/a (a) |
| **E** floor: `fun main() {}`, A's stubs | 20.9 | 8.1 | 11.5 | 10.9 | 0.58 | 0.03 | 0.01 |

(a) H and HP stop at the backend's first `unsupported` diagnostic (no Go for header declarations yet): no gofmt, no write, no go.mod completion, IrToGo cut short. Their process wall is not comparable with A; the analyze columns are.

(b) HP generates the stubs twice (the full set, then the reduced one), so its binding time is pessimistic.

Paired differences (A minus the other scenario in the same round, median of 5):

| | analyze wall | analyze CPU | process wall |
|---|---|---|---|
| A - H | **2.5 s** (0.4 .. 4.4) | 2.6 s | n/a |
| A - HP | **3.4 s** (1.4 .. 4.0) | 3.4 s | n/a |
| A - E | 3.1 s (2.5 .. 5.1) | 3.4 s | **5 s** (4 .. 8) |

Warm, 6 compiles in one JVM (`GOKT_SPIKE_REPEAT=6`), median of iterations 4 to 6, thread CPU:

| Scenario | analyze | lowerings | IrToGo | print + gofmt |
|---|---|---|---|---|
| A | 3.79 | 0.45 | 0.42 | 0.31 |
| H | 4.44 | 0.47 | (0.10) (a) | n/a |
| HP | 3.71 | 0.45 | (0.09) (a) | n/a |
| E | 3.13 | 0.27 | 0.00 | 0.00 |

Warm, program and library add about 0.7 s of analysis over the floor; H and HP are not measurably below A (iteration-to-iteration scatter is 0.5 s). The library's backend share warm is about 0.6 s (IrToGo and printing of 72 of 81 files).

**Estimate for a production header build of `app/`, cold:** analyze -2.5 to -3.4 s; backend -1.3 s (A's lowerings + IrToGo + print = 2.4 s; the program is 18 % of the user lines, so its own share is about 0.8 + 0.2 + 0.07 s); plus the copy of the cached library Go with its rewrite, not measured (70 files, estimated 0.1 to 0.3 s). Net **about -3.5 to -4.7 s of 26.5 s**. Warm: **about -1 s of 5.0 s**. Rule of thumb from A - E: a library line with bodies costs about 0.3 ms cold and 0.06 ms warm of frontend time (3.1 to 3.4 s, 0.7 s for 11.1 k lines of program and library), so a 50 k-line library would put about 15 s cold on every consumer build.

Appendix, first series (wall only, load 9 to 13, 5 rounds): analyze medians A 14.3 s, H 12.6 s, HP 13.9 s, E 12.1 s; paired A - H 1.9 s, A - HP 1.2 s, A - E 2.3 s. Same direction, more noise.

## Where a cold build of `app/` spends its time

```mermaid
pie showData title Cold gokt build of genki app/ today (A, median 26.5 s)
  "binding: go name resolution + stubs" : 8.0
  "frontend floor: stdlib + 102 k lines of stubs, cold JIT" : 11.5
  "frontend: program + library" : 3.1
  "backend: lowerings, IrToGo, gofmt" : 2.4
  "rest: JVM start, layout, go.mod completion" : 1.5
```

- **Binding, 8 s before the compile starts.** JVM uptime at the phase marks: layout loaded after 0.2 to 0.8 s, stubs ready after 8.0 s (median; 7.4 to 23.4 s across the runs, depending on the machine's load), with little CPU in the JVM. A `go` wrapper on `PATH` logged **107 `go` invocations, 7.0 s in total, one after the other**: about 50 `go list <candidate>` probes, 5.4 s (names such as `charm.land/bubbletea/v2/KeyEnter`: a function or type of an imported module is tried as a package first, longest prefix first, `GoBindings.requiredModule`); 40 x `go list -e <module>/...` for only 5 modules, 1.2 s (22 for `charm.land/bubbletea/v2`, 8 for lipgloss, 7 for websocket: listed once per name, not once per module); 5 closure listings of P-183 (0.24 s); 9 x `go env GOVERSION`, `go list -m all`, the go.mod completion. All binding-cache hits; this is the name-to-package resolution of P-60 / P-200, per build and not cached across builds. A header does not change it.
- **Frontend floor, 11.5 s.** The stdlib and 102 k lines of binding stubs on a cold JVM: what every build of `app/` pays with or without the library (the P-183 finding, confirmed).
- **Program + library frontend, about 3.1 s; backend about 2.4 s.** This is all a header can act on.
- **go.mod completion** (`go list -mod=mod -deps ./gen/...`, P-179): 0.8 to 1.6 s.

## Q1: what a header must keep, and where it comes from

| Construct | In the header | Why |
|---|---|---|
| `public` / `protected` declarations, `@PublishedApi internal` | signature, modifiers, annotations | resolution, overloads, `@GoName` / `@GoTags` |
| `inline` functions and accessors | the whole body | the consumer's `InlinePhase` copies it (and everything it calls must be in the header: Kotlin's public-API-inline rule already guarantees that) |
| default argument expressions | the expression, and every declaration it names, **also a private one** | `DefaultArgsLowering` copies the default to the call site (no `$default` function); Kotlin lets a default name a private declaration of the callee's scope |
| implicit types (`fun f() = ...`, `val x = ...`) | the resolved type written out, with its type-alias abbreviation and type annotations (`@GoNamedType`) | no body to infer from; the spike's renderer drops type annotations, production must not |
| `sealed` class / interface | **every** direct subclass, non-public ones as bodyless declarations | exhaustive `when` in the consumer: a dropped internal subclass would make a non-exhaustive `when` compile (silently wrong) |
| `enum class` | all entries in order | exhaustiveness, Go constants |
| `data` / `value` class, `object`, companion | the declaration with its primary constructor | `componentN`, `copy`, representation |
| field or accessor | a marker per property (backing field, custom getter / setter) | Go field `X` vs. method `X()` (ADR-0030 #7); genki's `override val type: String get() = "hello"` would otherwise read as a field |
| open class, interface with default bodies | non-abstract marker on members that had a body | override checks; Go `XBase`, `InitX`, `X_Method` helpers (P-41) |
| `const val` | the value | constant use |
| `internal` (not `@PublishedApi`) | dropped, or kept with a marker so the consumer still gets ADR-0045 #5's "internal of a dependency" error instead of "unresolved reference" | boundary |
| `private` | dropped unless reachable from a default or a sealed hierarchy | |
| `@file:GoBuild`, other `@file:` annotations | kept | the consumer's selection passes (P-126) |
| **Go names** | an annotation per declaration with the name that the library's own naming chose (function, constructor `NewX` / `newX`, field, method, enum entry, object variable, companion function, `@Throws` wrapper, key struct, erased interface) | the consumer must not recompute them: `GoNaming` numbers clashes per package in declaration order including private and internal declarations that the header no longer has (`Counter_2`), and `exportInternal` depends on the package count of the whole program |

**Produced from the tree.** The library's FIR has everything for the Kotlin part (resolved types, visibility, modality, sealed inheritors, `inline`, default expressions as source ranges); the Go names come from `GoNaming` of the library's backend run. So a production header is written at the end of the **library's own compile**: FIR skeleton (frontend-bridge, ADR-0001) plus the Go names (backend), like the binding stubs are written from `gokt-bind` JSON. The spike cut the original text by FIR-chosen ranges (keeps comments and KDoc for the IDE); a renderer of the FIR declarations is the alternative and would not need the source text.

**Where it lives.** With B' in the shared cache of P-183 (`build/gokt/cache` below the workspace `go.work`, else the project's): `libs/<key>/header/*.kt`, `libs/<key>/gen/**` and a small manifest. With B the header has to travel with the library: below the library's `build/gokt` for a `path:` library, inside the published module for a `module:` library (the module cache is read-only).

## Q3: B or B'

```mermaid
flowchart TB
  subgraph Bp["B': keep the gen/ layout, generate the library once"]
    K1["key: library sources, resources, gokt.yaml,<br/>compiler identity, binding closure keys,<br/>tags, line policy"] --> Q1{"cache hit?"}
    Q1 -- no --> LC["compile the library alone<br/>(multi-package names, all helpers exported)<br/>-> header + Go + manifest"]
    Q1 -- yes --> U1["header + Go from the cache"]
    LC --> U1
    U1 --> P1["consumer: own sources + header (stubs-like)<br/>-> own Go"]
    U1 --> R1["copy library Go into the program gen/<br/>rewrite import prefix and //line paths"]
  end
  subgraph B["B: call the library's own Go module"]
    L2["library build writes its gen/ + header<br/>(path:) or ships them in the module zip (module:)"] --> P2["consumer: own sources + header<br/>-> own Go importing the library module gen/..."]
    P2 --> M2["go.mod: require / replace the library module;<br/>version check compiler + rt"]
  end
```

| Concern | B' (gen/ kept, Go copied) | B (library's own Go module) |
|---|---|---|
| Frontend saving (this spike) | the same: the consumer analyses the header | the same |
| Backend saving | the library's lowerings, IrToGo and gofmt; a copy + rewrite instead | the same, no copy |
| Naming contract | inside one compiler version (the key has the compiler identity): the header's names are written and read by the same code | **across compiler versions** for a published library: names become a promise (ADR-0030 export mode, `api.txt`), the version check decides compatibility |
| Overload mangling (`Show_Int`), clash numbers (`Counter_2`) | recorded in the header, never recomputed | recorded, and part of the cross-version contract |
| Default arguments | expressions in the header; what they name must be exported Go | the same, and the names they reach are in another module's API |
| Class-model helpers (`XBase`, `InitX`, `SetXSelf`, `X_Method`) | the library is always generated in multi-package mode (P-41 exports) | the same, as exported API of another module |
| Program-wide backend scans | `MapKeys` (key struct `PKey` / `AsKey` of a library data class that only the program uses as a map key), `ErasedClasses` (`BoxAny` of a library class that only the program star-projects), `referencedInline` (a library `inline fun` that the program uses as `::f`) are computed over all user files today; the library's Go must have them **for every eligible exported class**, or the consumer reports a diagnostic | the same |
| Go import paths of the library | `<program module>/gen/...`: differ per program, so the cached Go needs an import-prefix rewrite per copy (or one cache entry per program module, which loses the sharing of P-183's workspace case) | `<library module>/gen/...`: fixed, no rewrite |
| `//line` paths | relative to the program today; rewritten on copy, debug builds (absolute paths) another key | relative to the library: Go resolves a relative `//line` name against the directory of the Go file, so the library's tree is relocatable |
| `module:` library | nothing new: its sources come from the module cache as today | its Go must be **in the module zip** (gen/ is ignored by `gokt init`'s `.gitignore`), generated by the author's compiler, or generated locally into `build/` and wired with a `replace`, which breaks a plain `go build` of a fresh clone (P-179) |
| `path:` library | nothing new | the consumer's build writes the library's `gen/` (a side effect on another project), or requires the library to be built first |
| Version check | none needed beyond the cache key | header records compiler and `rt` versions; a mismatch is a rebuild (path:) or an error (module:) |
| `gokt export` of the program | unchanged (library packages are in `gen/`, as today) | the exported surface names types of another module; `api.txt` and `docs/export.md` change |
| ADR-0045 rule 4 / gen/ layout | unchanged for users | changes (library packages leave the program's `gen/`) |
| IDE model | unchanged | the library's `gen/` is another Go module |

**Rough size** (a ticket each, in order): header emission from FIR + Go names, with goldens (M); consumer-side "foreign" declarations: `GoNaming` takes names from the header, `TypeMapper` / `GoCalls` / class lowerings treat header classes as classes of another Go package, 15 `userFiles` gates in `IrToGo` and 13 in `GoNames` reviewed (L); the library compiled alone in "library mode" (multi-package names, key structs / erased interfaces / inline-function Go for every eligible exported declaration) (M); the cache with its key, misses and the copy with import-prefix and `//line` rewrite (Go-side, tree based), byte-identical cached / uncached `gen/` (M); `@file:GoBuild`, `@GoEmbed`, `internal` diagnostics parity (S to M). B' in total: L (comparable to P-145 plus P-41). B: everything of B' except the copy, plus module wiring, publishing Go in a module, cross-version contract and version check, export surface change (XL).

## Recommendation

1. **Stay on A for this batch and the POC.** The header form works and does remove the library's analysis, but on the reference project it is about 4 s of a 26.5 s cold build (13 to 17 %) and about 1 s warm, for L-sized work with new wrong-hit risks (a cache key with seven parts, a naming contract, program-wide backend scans that become per-library). It is not the biggest cost of a consumer build.
2. **When it is done: B', not B.** The measurement does not separate them: the consumer's saving is the header analysis in both, B only saves the copy (0.1 to 0.3 s). B' keeps the naming contract inside one compiler version (the compiler is part of the key), needs no Go in a published module, no `go.mod` wiring, no change to ADR-0045 rule 4, `gokt export` or the IDE model, and a `module:` library keeps working from the read-only module cache. B adds a cross-version Go API contract (export-mode names as a promise, a version check, Go in the module zip) for one Go copy on disk.
3. **First the cheaper wins outside the compile:** (a) the name resolution of the binding step, about 7 s of every cold build of a project with module imports (list each module's packages once per build; keep the name -> package map across builds, keyed like the binding cache by `go.mod` / `go.sum` and the toolchain; one batched `go list -e` for the per-name probes); (b) a warm compiler for the CLI (`gokt serve`, the ADR-0032 follow-up): warm, the whole compile of `app/` is about 5 s.
4. **Revisit B' with numbers** when a library is several times genki's size (about 0.3 ms cold per library line with bodies, see above), or when the warm compiler is the norm and the remaining cold cost is the library.

## Open decisions for the owner

1. **Stay on A** (record the numbers as an ADR-0045 amendment, keep P-198 in `tbd/` as "B' when needed" or close it as not now), **or build B' now**.
2. If B' is built: the library's Go always carries the program-wide helpers for every eligible exported declaration (key struct + `AsKey` / `AsValue` of a data class, `XAny` erased interface of a generic class, a Go function for every public `inline fun`), which also changes A's output for libraries and makes it larger; or a program-only use of them is an error with a hint.
3. If B' is built: the cached library Go is relocated per program (import prefix `<program module>/gen/` and `//line` paths rewritten on copy, with a Go-side tree rewrite), or there is one cache entry per program module (simpler, but two programs of one workspace no longer share it, P-183's case).
4. A ticket for the binding name resolution (about 7 s per cold build): in the 0.6.0 batch (frozen at P-216) or after the release.
5. A ticket or `Q` row for the default-argument bug of A found on the way (below).

## Found on the way (A, independent of the header)

- **A default argument that names a private declaration of another Kotlin package generates Go that does not compile.** `DefaultArgsLowering` copies the default to the call site, and the copy reads unexported names of the other Go package. Repro (`/tmp/p198/defpriv`): `package lib; private val defaultGreeting = "hello"; private fun suffix() = "!"; fun greet(name: String, greeting: String = defaultGreeting + suffix())`, called as `greet("world")` from `package app`: `gokt build` succeeds, `go build ./gen/...` fails with `undefined: lib.defaultGreeting` and `undefined: lib.suffix`. Kotlin allows this (the default is evaluated in the callee's scope). Same for a library under ADR-0045 A, and a header must keep such declarations (Q1 table).
- **Relative `//line` names are resolved by Go against the directory of the Go file** (`go doc cmd/compile`): the repro's error reads `gen/cmd/app/src/main/kotlin/app/Main.kt:6:37`. Known and accepted for breakpoints (Q3); it matters for B' copies (the `//line` paths must be rewritten per program anyway).
- **Prototype gaps** (what a production header must do that the spike did not): no Go-name annotations; property accessor shape lost (`override val type: String get() = "hello"` reads as a field); rendered inferred types drop type annotations (`@GoNamedType`) and type-alias abbreviations; private declarations reached from a default are dropped (genki has none: the header analysed without errors); non-public sealed subclasses are kept by the code but genki has none, so that path is untested; imports are pruned by referenced simple names with operator names always kept.

## Prototype (throwaway, not in the tree)

The prototype is **not** left in the source tree: it is saved as `docs/research/2026-12-p198-header-spike.prototype.patch` (applies with `git apply` to the tree this note was written in, b21efdf plus the staged P-217 / P-220 / P-225 work; every hunk marked `P-198 SPIKE`, every switch an environment variable, so a build without them behaves as before) and was removed from the tree afterwards. What it contains:

- `compiler/frontend-bridge/src/main/kotlin/gokotlin/frontend/HeaderSpike.kt` (new): the header writer (FIR decides, PSI ranges cut).
- `compiler/frontend-bridge/src/main/kotlin/gokotlin/frontend/Session.kt`: `GOKT_SPIKE_EMIT_HEADER=<dir>` calls it after the resolve; `GOKT_SPIKE_TIMES` prints the resolve time.
- `compiler/driver/src/main/kotlin/gokotlin/driver/Driver.kt`: `GOKT_SPIKE_TIMES` prints wall and thread CPU time per phase.
- `cli/src/main/kotlin/gokotlin/cli/Main.kt`: `GOKT_SPIKE_HEADER`, `GOKT_SPIKE_APP_STUBS`, `GOKT_SPIKE_EMPTY`, `GOKT_SPIKE_REPEAT`, phase marks with JVM uptime.
- Scripts and data outside the repo: `/tmp/p198/scripts/bench.sh`, `/tmp/p198/scripts/bench2.sh`, results in `/tmp/p198/bench*/results.txt`, headers in `/tmp/p198/header*`.

## Re-measure on master 2026-12-19 (P-198a)

Why: the spike (2026-12-11) was measured before P-229 (name resolution), P-250 (start-up cache), P-252 (the native `gokt` binds and resolves, the JVM only compiles) and P-254 (`gokt serve`). ADR-0045 (amendment of 2026-12-14) decided B' on those expectations; this re-measures the one number that decides it.

**Result in short.** On master the header saves **about 3.5 s of a 15.1 s cold build (about 23 %)** and **about 1.7 s of a 7.1 s warm build through `gokt serve` (about 24 %)** of genki `app/`. Both are far outside the spread (cold IQR of the paired frontend difference 1.0 to 1.8 s, warm 0.68 to 0.76 s; every paired round positive). Stop condition of the ticket (warm saving inside the spread): **not met**, P-198b may start.

### Method

- **Tree and CLI.** A copy of master (`gokotlin-P198a`, 0.13.0-alpha, Kotlin 2.4.21), `./gradlew :cli:installDist`, `gokt-jvm` of that distribution; the native `gokt` is the checkout's (`build/gokt-native/gokt`). Prototype: `docs/research/2026-12-p198-header-spike.prototype.patch`, ported by hand (the JVM no longer binds: the switch is in `Gokt.compile` and the timers in `Driver.compileOnce` / `Pipeline.run`; every timer line goes to `/tmp/p198a-spike/times.log` with the epoch millisecond, because the daemon's stderr is not the caller's). The A / H switch is a file `app/spike-header` (holds the header directory): present = the library sources are dropped and the header `.kt` files are analysed like binding stubs; absent = today. A header fix of this port: an interface member with a block body is written `{ TODO() }` (the old `= TODO()` made `fun init(ctx: PluginContext) {}` a `Nothing` function: "Return type 'Nothing' needs to be specified explicitly").
- **Project.** genki frozen copy of the cost work (`~/.cache/gokt-bench/genki`, copied to `/tmp/p198a/genki`, the original genki repo untouched; `rt` replaced by the tree's `rt`): the library is the repo root (84 files, 11 258 lines), `app/` the program (11 files, 3 195 lines, 22 % of the user lines), 103 stub files, binding cache warm, the start-up cache (AOT, P-250) of the toolchain present (the normal state of a user after the first build). The header of the library: 84 files, 11 342 -> 4 891 lines (228 non-public declarations dropped, 692 bodies and initialisers removed, 30 inferred types written, 410 imports pruned). The frontend accepts it without an error; the backend then stops at the first of the consumer-side "unsupported" diagnostics (the production work P-198c), so H's process wall is not a whole build and the backend of H is **estimated** (below), as in the spike.
- **Cold.** One JVM per build: `GOKT_SERVE=off gokt-jvm build --no-cache` in `app/`, 10 rounds, A and H interleaved (the order alternates per round), paired by round, medians with IQR and min / max.
- **Warm.** The native `gokt build --no-cache` with `GOKT_COMPILE_TOOLCHAIN` / `GOKT_COMPILE_CLASSPATH` of the distribution and a private `GOKT_SERVE_DIR`, so the compile goes to one daemon (`gokt serve`, default heap) that was started by the first build and stopped at the end; 3 A and 3 H builds as warm-up (not counted), then 12 rounds A / H interleaved in that one daemon.
- **Phases.** `pre` = process start to the start of the compile (JVM start for cold, the native `gokt`: resolve, `go` calls, binding, stubs, request); `analyze` = `FrontendBridge.analyze` (of which `fir` = FIR resolve and check; the rest is Fir2Ir and the checkers after it); `lowerings`, `irToGo`, `print + gofmt + write` of `Driver`; `post` = end of the compile to the end of the process (the go.mod completion `go list -mod=mod -deps`, P-179).
- **Quiet machine.** Another agent compiled in `gokotlin-P387` the whole time (many short Gradle runs). Before every build the series waited until no process with that path in its command line ran (checked per build, 30 s poll). Waits: cold series r0 A 90 s, r1 H 570 s, r1 A 30 s, r2 A 30 s, then none; **warm series: no wait**; the `go` timing run waited until quiet as well. Load average at the start of the cold builds 4 to 5 (desktop, the compile of the other agent between its runs), no other compile overlapped a measured build.

### Numbers

Cold (10 rounds, seconds; median, IQR, min .. max):

| Phase | A (today) | H (header) | A - H paired median (min .. max) |
|---|---|---|---|
| process wall | 15.10 (14.81 .. 15.32; 14.71 .. 16.08) | 11.31 (a) | 3.81 (1.87 .. 4.57), 10 of 10 positive |
| pre (JVM start, native resolve, binding, stubs) | 1.36 (1.30 .. 1.40) | 1.29 | 0.04 (not a saving) |
| frontend: `analyze` | 9.46 (9.32 .. 9.57; 9.16 .. 9.79) | 7.99 (7.88 .. 8.16) | **1.46** (0.97 .. 1.95), IQR 1.04 .. 1.75 |
| of it FIR resolve + check | 7.72 | 6.60 | 1.18 (0.73 .. 1.44) |
| lowerings | 1.16 | 1.07 | 0.10 (-0.26 .. 0.15) |
| IrToGo | 2.26 (2.22 .. 2.31) | (0.59) (a) | >= 1.71 |
| print + gofmt + write | 0.42 | n/a (a) | |
| compile of the request, total | 13.26 | (9.74) (a) | (3.58) |
| post (go.mod completion) | 0.37 | n/a (a) | |

Warm, `gokt serve` (12 rounds):

| Phase | A (today) | H (header) | A - H paired median (min .. max) |
|---|---|---|---|
| process wall | 7.07 (7.02 .. 7.14; 6.91 .. 7.37) | 4.98 (a) | 2.08 (1.06 .. 2.38) |
| pre | 0.98 | 0.99 | -0.02 |
| frontend: `analyze` | 3.82 (3.80 .. 3.93) | 3.14 (3.13 .. 3.15) | **0.69** (0.62 .. 0.80), IQR 0.68 .. 0.76 |
| of it FIR resolve + check | 3.12 | 2.56 | 0.58 |
| lowerings | 0.55 | 0.41 | 0.13 (-0.01 .. 0.26) |
| IrToGo | 1.03 (1.02 .. 1.04) | (0.19) (a) | >= 0.85 |
| print + gofmt + write | 0.33 | n/a (a) | |
| post | 0.32 | n/a (a) | |

(a) H stops at the first backend diagnostic (no Go for header declarations yet): IrToGo is cut short, nothing is printed, no go.mod completion. Their wall and compile totals are not whole builds; the frontend rows are.

**Where a cold build of `app/` spends its time now (A, 15.1 s):** the process start and the native binding 1.4 s (a `go` wrapper timeline of one A build: 14 `go` runs between 0.12 s and 1.36 s, 1.2 s of them in total; the 107 sequential `go` runs and the 7 s of the spike are gone, P-229), the compile 12.9 s (frontend 9.5 s, of which the floor of the stdlib and 103 stub files is most; lowerings 1.2 s; IrToGo 2.3 s; print + gofmt 0.4 s), the go.mod completion 0.3 s (3 `go list -mod=mod`, 0.1 s of `go` time). Warm (7.1 s): native binding and request 1.0 s, compile 5.8 s (frontend 3.8, lowerings 0.55, IrToGo 1.0, print 0.33), completion 0.3 s. With the start-up cache and the name-resolution fix the cold build went from 26.5 s (spike, other machine load) to 15.1 s, and the frontend floor is no longer 11.5 s; the library's share did not shrink with it.

### Estimate of a production header build

Library share of the backend by the program's 22 % of the user lines (11 of 95 files for the printed files). The IrToGo and lowerings of H are cut short, so the estimate takes A's numbers:

| | cold | warm |
|---|---|---|
| frontend (measured, A - H) | -1.46 | -0.69 |
| lowerings (measured) | -0.10 | -0.13 |
| IrToGo: library part of A's (78 %) | -1.76 | -0.80 |
| print + gofmt + write: library part of A's (88 % of the files) | -0.37 | -0.29 |
| copy of the cached library Go with the rewrite (not measured, 84 files; estimate +0.1 .. +0.3) | +0.2 | +0.2 |
| **net** | **about -3.5 s (3.2 .. 3.8) of 15.1 s, 23 %** | **about -1.7 s (1.5 .. 1.9) of 7.1 s, 24 %** |

The measured walls point the same way (cold -3.8 s, warm -2.1 s, which also leave out the printing and the completion of H). The share of the library has grown relative to the spike (cold 13 to 17 %): the floor is cheaper now, the library is not. Frontend cost per library line with bodies: cold 0.13 ms (1.46 s / 11.3 k lines), warm 0.06 ms; backend about 0.3 ms cold and 0.12 ms warm per library line (IrToGo, lowerings and printing together).

### What is not covered

- The estimate of the backend is a share, not a measurement; P-198e measures the real copy (0.1 to 0.3 s was an estimate of the spike) and the miss cost (a cold library-mode compile is paid once per key; the header-emitting build of the library took the same time as a normal one).
- One project (genki, frozen at 0.6.2-alpha sources: 84 library files). The header of the prototype keeps no Go names (production work); the saving of a production header can be a little lower from larger headers (Go-name annotations, default-argument dependencies) and from the cache hit path; the frontend part cannot be lower than measured here unless the header grows by more than a third.
- Library and program in separate `gokt build`s of one workspace (a library built before) is the same cost to the program as measured; the first build with a cache miss pays the library compile once.
