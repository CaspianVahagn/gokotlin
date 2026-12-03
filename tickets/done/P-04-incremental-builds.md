# P-04 · Incremental builds and compile performance

| Field | Value |
|---|---|
| Stage / WP | S8 (plan S8.2) |
| Depends on | R-01; P-48 for the Gradle task wiring |
| Route | research done (this refinement) → scout for P-04, P-48 (cheap, no owner decision), P-49 (warm JVM or pre-analysed stdlib, ADR-0032 Proposed, needs owner decision 1) |
| Spec | docs/open-questions.md (Q23 Q27 Q28 Q36 Q176 Q220 Q226 Q227), ADR-0001, ADR-0026 |

## Goal
A rebuild with unchanged inputs costs about a JVM start plus the binding-cache check, not a full analysis; a one-file change is clearly faster than a clean build (plan S8.2: "benchmark recorded"); the binding cache key covers the environment that changes `go list`.

## Measurements (2026-12-03, this machine: 16 threads, 31 GB, JDK 25.0.5, Go 1.27.2, linux/amd64)
Setup: `mise exec -- ./gradlew :cli:installDist`, then a copy of `tests/e2e/gin_sqlite` in `/tmp/p04/g` (go.mod `replace` of `rt` made absolute), `GOWORK=off GOKT_BIND_DIR=<repo>/bind`, command `cli/build/install/gokt/bin/gokt build`, wall clock of one run (single samples after the first warm run, noise about +-0.3 s).

| Scenario | Wall time | Notes |
|---|---|---|
| gin_sqlite, empty `build/` (cold binding cache: `gokt-bind` + `go list` per package) | 11.7 s, 12.4 s | |
| gin_sqlite, warm binding cache, nothing changed ("no-op") | 8.3 s, 8.4 s | the full frontend + backend run again; `gen/` is deleted and rewritten |
| gin_sqlite, all `.kt` touched (mtime only) | 8.2 s | nothing is keyed on content or mtime |
| gin_sqlite, `GOKT_BIND_TRANSITIVE=0` | 6.3 s | 31 stub files / 35 469 lines of stubs become fewer (Q220: +2 s) |
| `gokt stubs` only (bind cache hit), gin_sqlite | 0.8 s to 1.0 s | cache read + stub writing |
| hello world (`fun main`, no Go imports), stdlib only | 4.5 s to 5.0 s | 53 stdlib files, 5 685 lines (`find stdlib/src`) |
| `java -version` (JVM start) | 0.02 s | |
| `go build ./...` of the generated gin_sqlite | 0.9 s to 1.1 s (Go build cache warm) | |

Where the time goes (JFR `profile` settings, 539 execution samples of one no-op gin_sqlite build, classified by the deepest recognisable frame):

| Phase | Samples | Share |
|---|---|---|
| FIR resolve (`fir.resolve`, total resolve) | 208 | 39 % |
| FIR checkers (`fir.checkers` / `fir.analysis`) | 137 | 25 % |
| Fir2Ir | 75 | 14 % |
| gokotlin backend (lowerings, IR to Go AST, printer) | 20 | 4 % |
| bind cache reads | 26 | 5 % |
| raw FIR / parsing | 23 | 4 % |
| other (class loading, JIT, startup) | 47 | 9 % |

Conclusions:
1. About 80 % of a build is the Kotlin frontend (resolve + checkers + Fir2Ir) over **stdlib + stubs + user code**. The user's 202 lines are noise: the stdlib alone costs about 4.5 s, and the stubs of gin_sqlite add about 3.8 s (35 k lines, three times the stdlib).
2. The backend is 4 %: caching on the output side buys nothing, the frontend input is what matters.
3. Stdlib warnings (Q28) are already filtered in `Driver.kt` (`<stdlib>/` diagnostics are dropped, lines 51-53); the Q28 half of this ticket is done, only a regression test is missing.
4. `GOWORK=off` (Q17/Q36) is already forced in `BindRunner` (line 39) and `Gokt.run`; the remaining Q36 gap is `GOFLAGS`, `GOTOOLCHAIN`, `GOPROXY` and, more important, the **content of `replace`d local modules** (a `replace x => ../local` edit does not change `go.mod`, so the cache entry of `x`'s packages is stale).
5. **The cost is mostly a cold JVM, not the stdlib size.** `./gradlew goldenTest --rerun-tasks` ran 249 cases in **1 min 43 s total wall** (`time`, including Gradle start, compiling the repository and a `go run` per case; the golden runner compiles one case at a time in one JVM, `GoldenRunner.kt`: the bridge is serial, Q27). Every one of those compilations analyses the whole 5.7 k-line stdlib again, so a warm in-process compile is well under 0.4 s against 4.5 s for the first one in a fresh JVM. A warm JVM (daemon, option D) therefore removes about 90 % of the hello-world cost **without any change to Kotlin compiler internals**; the klib route (C) would remove the work itself but is the expensive one. (An isolated warm-compile number needs a harness in `compiler/driver`; P-49 step 1 records it.)

## Options (compiler-internal cost, ADR-0001)

| Option | What it removes | Internals touched (all in `frontend-bridge`) | Cost / risk |
|---|---|---|---|
| A. **Whole-build skip**: a digest of {sources, stub files, stdlib resource digest, compiler version, go.mod, go.sum, GOFLAGS/GOTOOLCHAIN, `replace` target digests, flags} stored in `build/gokt/last-build`; equal digest and an intact `gen/` means exit 0 at once, no `gen/` delete | the no-op rebuild (8.3 s to about 1 s, the JVM start + hashing + bind cache check) | none | S; trivially correct if the digest is complete; does not help the first build after any change |
| B. **Gradle task inputs/outputs** (`goktBuild` declares sources, go.mod, go.sum, toolchain classpath as inputs, `gen/` as output; build cache enabled) | the no-op rebuild inside Gradle; CI and a second checkout with a remote cache get `gen/` for free | none (plugin only) | S; the plugin comment says the tasks never run up to date because `replace` targets are inputs it cannot see: P-48 adds them from `go list -m -json` or `go.mod` parsing |
| C. **Pre-analysed stdlib and stubs as klib-like metadata** (stdlib compiled once at gokotlin build time to a klib: FIR metadata + serialized IR; the user session gets it as a library dependency, `-Xstdlib-compilation` off for the user module) | the 4.5 s stdlib cost of every build; with a klib per binding package (keyed like the binding cache) also most of the 3.8 s stub cost | `KlibSerializer` / `K2KlibMetadataSerializer`-style serialization, `FirKLibDeserializedSymbolProvider`, the IR linker (`WebIrLoadingPipelinePhase` in the research note), builtins from the klib instead of the module; `-Xklib-ir-inliner` so inline stdlib bodies reach user code pre-inlined (today they are inlined from source by the lowering `Phases.kt`) | L; this is the plan "(a) klib" row of `docs/research/2026-12-kotlin-compiler-embedding.md`; the one-IR-module assumption of `FrontendResult` (`stdlibFiles`, `userFiles`), the stdlib-specific lowerings (intrinsics, `@GoIntrinsic`, Unit/Nothing rules) and the golden `//line` guarantees all see a different IR shape; internals change every release (ADR-0001 pin). Expected: build floor about 1.5 s (JVM start, user-file analysis, backend) |
| D. **Build daemon** (`gokt daemon`: one long-lived JVM, the CLI and the Gradle tasks talk to it over a unix socket) | JVM start + JIT warm-up; analysis repeated in one JVM is faster, but the stdlib is still analysed per request unless C is also done | none, but `FrontendBridge` is `@Synchronized` and the IntelliJ environment is created once and never disposed (Q27): concurrent requests need a queue or a per-request environment; memory leaks across requests (Q27) | M; lifecycle (start, idle timeout, version mismatch, the Gradle daemon JDK 25 requirement Q225) is the bulk of the work. A cheaper variant is a **Gradle worker with a persistent classloader** (the plugin already runs `javaexec` per command) |
| E. **Skip checkers for stdlib and stub files** | up to the 25 % of the checker share that stdlib/stubs account for (about 18 % of the build if the stdlib/stub part is 70 % of checker work) | the session's checker configuration per file (`FirSession` checkers cannot be filtered by file today; needs a custom `FirDiagnosticReporter` filter or running only the user files through the checker pass): `FirCheckersPipeline` API | M; internals; uncertain, needs a spike (P-49 step 1) |
| F. **File-level incremental (recompile only changed files)** | one-file edits | FIR + Fir2Ir are whole-module; Kotlin's own incremental compilation tracks symbol-level lookups in the JVM backend (`IncrementalCompilation` / BTA), not available for this IR path | XL and risky: Go packages are generated per Kotlin package, inlining crosses files, and the output must be byte-deterministic (DoD 6). Not recommended before C and A |

Kotlin's Build Tools API (BTA) does the JVM-backend incremental caching and a compiler daemon; it does not apply to a custom FIR-to-Go pipeline, so there is no off-the-shelf incremental path: C is the equivalent of "the stdlib is a dependency", A/B the equivalent of Gradle's up-to-date check.

## Scope
- in (P-04 itself, scout): option A in `Gokt.build` (digest and skip, `--no-cache`/`gokt clean` resets, a test that proves the skip and that every digest input invalidates), Q36 key additions (`GOFLAGS`, `GOTOOLCHAIN`, `GOPROXY`, digests of local `replace` targets, in `BindingCache.key`, bump `DATA_REVISION` only if the key layout needs it), a test that stdlib diagnostics never print (Q28), a benchmark script `scripts/bench-build.sh` (the table above, three runs each, median) and the recorded numbers in the completion note
- in (P-48, scout, split): the Gradle wiring (B)
- in (P-49, research then scout, split): D or C, depending on owner decision 1 (ADR-0032)
- out: option F; native image (S8.7)

## Deliverables
- `cli/.../Gokt.kt` digest + skip, `compiler/driver/.../BindingCache.kt` key, tests in `cli` and `driver`
- `scripts/bench-build.sh`, numbers in the completion note, `docs/dev-setup.md` mention
- `docs/dialect.md` unchanged (no user-visible language change; `gokt clean` is P-03)

## Acceptance criteria
- [x] gin_sqlite no-op rebuild is at most 1.5 s (measured, recorded; today 8.3 s)
- [x] an edit of one `.kt` file, `go.mod`, `go.sum`, a `replace`d local module, `GOFLAGS`, or the compiler version rebuilds; nothing else does (unit tests per input)
- [x] `gen/` is byte-identical between a skipped and a full build (DoD 6)
- [x] Q23 Q27 Q28 Q36 dispositioned (Q28 already done in `Driver.kt`; Q23 and Q27 pointed at P-49)
- [x] Definition of Done (CLAUDE.md) satisfied

## Open decisions (owner)

**Owner decision 2026-12-03 (#1):** (b) A + B + D: warm compiler JVM next (P-49), no pre-analysed stdlib for now.

**Owner decisions 2026-12-03:** #2 = (a) hash the files of local `replace` targets (build digest and binding cache). #3: (a) by default (no change to today's contract; owner may override). #1 still open (P-49).
| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | How far to go for compile speed in the alpha | (a) stop at A + B (no-op fast, first build 4.5 s to 12 s as today); (b) A + B + D (warm JVM: a daemon, or a persistent Gradle worker for the plugin tasks); (c) A + B + C (klib-like pre-analysed stdlib and stubs, removes the work, build floor about 1.5 s cold); (d) all | (b) as P-49 after A/B: the golden numbers (conclusion 5) say warm analysis is already about 10x faster, D touches no Kotlin internals, and the plugin already runs a separate JVM per task (ADR-0026), so a persistent worker is natural there (Q27 asks for a request queue, the bridge stays one-at-a-time). C only when cold CLI starts (CI, `gokt run` from a shell) still hurt after D: it is L and lives on internals that change per release. A and B first either way: small, no risk, they cover the edit-nothing case |
| 2 | Is `replace`d local module content part of the cache digest | (a) yes, hash the files of every local `replace` target (also for the binding cache); (b) no, document "after editing a replaced module run `gokt clean`" | (a): wrong cache hits that need `clean` are the worst kind of bug, and the cost is hashing a few directories; do (b) only if hashing a big module tree is slow (measure) |
| 3 | Should a skipped build still run `go build`/`vet` checks | (a) no, `gokt build` only produces `gen/`; (b) yes | (a): same contract as today |

## Completion note
- Date: 2026-12-03
- Summary: option A. `Gokt.build` computes a `BuildDigest` (`cli/.../BuildDigest.kt`): sha256 parts for the Kotlin sources (path + content), `go.mod`, `go.sum`, the files of every local `replace` target (`gokotlin.driver.LocalReplaces`, owner decision 2 = a), the toolchain (gokt + Kotlin version and name/size/mtime of every class-path jar, Q312), the Go version, the flags (`--debug`, `--bind-transitive`) and `GOFLAGS`/`GOTOOLCHAIN`/`GOPROXY`. After a successful build it stores the digest and a digest of `gen/` in `build/gokt/last-build`; the next build with an equal digest and an untouched `gen/` prints `gokt: gen/ is up to date` and exits 0 without binding, compiling, deleting or rewriting anything and without `go build`/`vet` (owner decision 3 = a). A missing or edited file in `gen/` rebuilds (the stored `gen/` digest), a failed build forgets the digest, `--no-cache` forces a build, the digest is stored from the inputs after the build (go list may complete `go.mod`/`go.sum`) unless the sources changed during it. `BindingCache.key` got the same replace digest and the three environment values (Q36); the layout of the key changed, old entries are simply never hit, so `DATA_REVISION` stays 3. `LocalReplaces` parses single-line and block `replace`, local = `./`, `../`, absolute, names targets as written in `go.mod` (relocatable), skips `.git` and the project's own `gen/`/`build/`. `gokt` also got `clean`, `--version`, help etc. (P-03 progress note).
- Benchmark (`scripts/bench-build.sh`, written as the ticket describes: the table of the measurements, `RUNS=3`, median; setup in the script header):

| Scenario (this machine, `mise exec -- scripts/bench-build.sh`, median of 3) | Before (2026-12-03 refinement) | After |
|---|---|---|
| gin_sqlite, empty `build/` (cold binding cache) | 11.7 s, 12.4 s | 11.02 s |
| gin_sqlite, warm binding cache, full build (`--no-cache`) | 8.3 s, 8.4 s (was the "no-op") | 8.07 s |
| gin_sqlite, nothing changed (the no-op skip) | 8.3 s | **0.17 s** |
| gin_sqlite, all `.kt` touched (mtime only) | 8.2 s | 0.18 s (skipped: content, not mtime, is the input) |
| gin_sqlite, one `.kt` edited (full build) | not measured | 8.05 s |
| gin_sqlite, `GOKT_BIND_TRANSITIVE=0` (full build) | 6.3 s | 6.45 s |
| gin_sqlite, `gokt bind` (bind cache hit) | 0.8 s to 1.0 s | 0.77 s |
| hello world, stdlib only (full build) | 4.5 s to 5.0 s | 4.33 s |
| hello world, nothing changed (the no-op skip) | 4.5 s | 0.18 s |
| `java -version` | 0.02 s | 0.02 s |
| `go build ./...` of the generated gin_sqlite | 0.9 s to 1.1 s | 0.85 s |

  The no-op is 0.17 s (JVM start, hashing 8 sources, `go env GOVERSION`, hashing `rt`, `gen/`): the 1.5 s criterion is met by a factor of nine. The first build after any change is as slow as before (conclusion 1 of the measurements: P-49).
- Deviations from ticket/spec (+ ADR link): none. A stray positional argument of `build`/`run` is now a usage error (Q315, P-03 part).
- Findings / open questions added to docs/open-questions.md: Q310 (forced `GOFLAGS`/`GOTOOLCHAIN` of `GoBindings` vs the key), Q311 (hashing a big `replace` tree), Q312 (jar mtime in the toolchain fingerprint), Q314 (`LocalReplaces` source shared with the plugin build). Dispositions: Q28 resolved (`Driver.kt` filter, new `DriverTest` case), Q36 resolved (key + digest), Q23 and Q27 pointed at P-49; Q303 is this ticket's refinement note.
- Tests: `CliTest` (skip proven by the `skipped` flag, an unchanged `gen/` mtime and the missing bind log lines; per input: a `.kt` edit, a new and a deleted `.kt`, `go.mod`, `go.sum`, a file of a replaced module, an edited and a deleted `gen/` file, no `gen/`, `--no-cache`, `--debug`, `--bind-transitive`; not inputs: mtime, `README.md`, a non-Kotlin file; the env, toolchain jars and Go version through `BuildDigest.compute` parameters; a failed build forgets the digest; skipped and full builds give identical `gen/` bytes), `BindingCacheTest` (replace target edit, new file, `GOFLAGS`, `GOTOOLCHAIN`, `GOPROXY` miss; other variables do not), `LocalReplacesTest`, `DriverTest` (Q28).
- Verification: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` BUILD SUCCESSFUL; `./gradlew :cli:installDist` + `./gradlew -p gradle-plugin check` BUILD SUCCESSFUL (10 tests); `./gradlew releaseDryRun` OK (`HELLO, GOKOTLIN`); `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` clean.
