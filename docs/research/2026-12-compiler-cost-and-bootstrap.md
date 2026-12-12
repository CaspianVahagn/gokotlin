# Compiler cost per stage, and what can move into the native `gokt`

Date: 2026-12-12 · Owner request: "Which stage of the compiler eats how much time and compute … which parts of the compiler can be coded into the gokt binary. Faster startup, faster compilation, lower memory footprint. The app uses as few JVMs as possible, mostly gokt and Gradle task management, so the compiler should be bootstrapped. Just the plan."

Status: assessment and plan. Owner decision 2026-12-12: do the memory fixes and move everything that can move into `gokt` first (tickets P-249..P-255: P-249 leak, P-250 JVM runtime tuning, P-251..P-253 into `gokt`, P-254 `gokt serve`, P-255 less frontend input); the native image (step 5) is **postponed**; an own frontend (step 6) was never the goal.

## 1. How it was measured

| | |
|---|---|
| Machine | 16 cores, 31 GB, Linux, JDK 25.0.5 (Temurin), Go 1.26 |
| Compiler | master `1e1f1b6` (after P-246), `cli/build/install/gokt/bin/gokt-jvm` |
| hello | `gokt init` scaffold: 14 lines of Kotlin, 3.2 k lines of Go stubs |
| genki | copy of genki (`/tmp/genki-bench`): root library 11.3 k lines, app 3.2 k lines, **103 k lines of Go stubs** (104 files), stdlib 7.7 k lines |
| Wall, CPU, RSS | `os.wait4` of the process (user + sys of all threads, peak RSS), median of 3 to 5 runs, bind cache warm, `build --no-cache` |
| Stages | JFR (`settings=profile`, `stackdepth=4096`), main-thread samples classified by the outermost gokotlin / Kotlin package on the stack |
| Warm | the existing `WorkerMain` (ADR-0032) driven over its pipe protocol, 10 to 12 builds in one process |

Scripts (scratch, not in the repo): `/tmp/gkbench.py`, `/tmp/jfrstage.py`, `/tmp/jfrjvm.py`, `/tmp/warmclient.py`.

## 2. Where the time and compute go

### Cold build (one JVM per build, what the CLI and the native `gokt` do today)

| Run | Wall | CPU (all threads) | Peak RSS |
|---|---|---|---|
| `gokt --version` (native) | 0.00 s | 0.00 s | 13 MB |
| `gokt-jvm --version` (JVM floor) | 0.09 s | 0.16 s | 64 MB |
| hello, nothing changed (digest skip) | 0.20 s | 0.50 s | 81 MB |
| **hello, compile** | **6.1 s** | **34 s** | **590 MB** |
| **genki root, compile** | **18.0 s** | **115 s** | **1.35 GB** |
| **genki app, compile** | **19.6 s** | **125 s** | **1.54 GB** |
| `go build ./...` of genki's `gen/` (Go cache warm) | 0.1 s | 0.4 s | 126 MB |

**CPU is 5.5 to 6.5 times the wall time, and most of it is the JIT compiling the Kotlin compiler.** JFR `jdk.CompilerStatistics`: 28 s of the 34 CPU-seconds of hello and 98 s of the 125 of genki are JIT compilation (15 k / 29 k methods); GC pauses are 0.1 to 0.4 s, class loading about 10 k classes, metaspace 62 to 71 MB, heap peak 195 MB (hello) / 856 MB (genki). The main thread runs mostly interpreted or C1 code while 8 C2 threads compile the compiler in the background.

### Main-thread time per stage (share of JFR samples)

| Stage | hello | genki root | genki app | Owner |
|---|---|---|---|---|
| Kotlin frontend: FIR resolve | 40 % | 31 % | 31 % | Kotlin (FIR) |
| Kotlin frontend: checkers | 20 % | 19 % | 18 % | Kotlin (FIR) |
| Kotlin frontend: Fir2Ir | 13 % | 11 % | 11 % | Kotlin |
| Kotlin frontend: raw FIR from the light tree (parsing) | 8 % | 7 % | 7 % | Kotlin |
| **Kotlin frontend, total** | **~83 %** | **~70 %** | **~68 %** | |
| bind on a cache hit (JSON read, stub generation, source scan, `go list`) | 6 % | 15 % | 14 % | gokotlin (`driver`, `stubgen`) |
| gokotlin lowerings (`Phases`) | 6 % | 6 % | 5 % | gokotlin (`backend`) |
| IR → Go AST (`IrToGo`, incl. the P-245 second pass) | < 1 % | 7 % | 9 % | gokotlin (`backend`) |
| Go printer + `gofmt` subprocess | < 1 % | 1 % | 1.5 % | gokotlin (`goast`) |
| digest, files, CLI | 2 % | 2 % | 3 % | gokotlin (`cli`) |

```mermaid
pie title genki app, main thread (cold build, 19.6 s)
  "FIR resolve" : 31
  "FIR checkers" : 18
  "Fir2Ir" : 11
  "Parsing (light tree)" : 7
  "bind (cache hit)" : 14
  "IrToGo" : 9
  "lowerings" : 5
  "printer, gofmt, CLI" : 5
```

**What the frontend reads.** For genki the frontend analyses 11 to 14 k lines of user code, 7.7 k lines of stdlib and 103 k lines of generated Go stubs: about 85 % of its input is not the user's code. An indication of what the stubs cost: genki root with `--bind-transitive 0` (fewer stub packages; the build then fails with type errors, so it stops after the frontend) took 11.9 s instead of 18.0 s. ADR-0032 measured 13.8 k stub lines at about 0.3 s warm.

### Warm build (one long-lived compiler process)

| Project | 1st build | 2nd | 3rd | steady state | heap after build | RSS |
|---|---|---|---|---|---|---|
| hello | 6.4 s | 2.3 s | 1.5 s | **0.9 s** (8th build on) | 81 MB | 770 MB |
| genki app | 18.8 s | 11.3 s | 8.0 s | **7.9 s** | 1.7 to 2.5 GB | 4.9 GB (`-Xmx4g`) |
| genki root (same process, after the app) | | | | **7.4 s** | grows by about 235 MB per build | |

- A warm process takes hello from 6.1 s to 0.9 s, but **genki only from 19 s to 7.5 to 8 s**: for a real project the frontend work itself is the cost, not only JVM start and JIT.
- **Leak (new finding, Q612):** the heap after each genki build grows by about 235 MB. With `-Xmx2g` (the Gradle plugin's setting) the worker dies with `OutOfMemoryError` in the Kotlin parser during the second genki-app build; with `-Xmx4g` the 17th build hits the limit (46 s, then the worker is gone). The plugin's 60 % rule and its fallback to a JVM of its own hide this from the user, at the price of a cold build. ADR-0032 had seen 1.16 GB live for genki.
- **Fixed in P-249 (2026-12-12):** the backend's `HoistedNames` registry held each build's IR, and through it the FIR and the light trees, in a static map. Since then a warm process holds 14 MB after a full collection after every genki build (20 builds of app and root alternately at `-Xmx2g`); numbers in ADR-0032 ("Amended in P-249").

### Cheap JVM-level levers (measured, no code change)

| Variant | hello wall / CPU / RSS | genki app wall / CPU / RSS |
|---|---|---|
| baseline | 6.2 s / 33 s / 592 MB | 19.1 s / 123 s / 1.54 GB |
| **AOT cache** (JDK 25, JEP 483/514/515: `-XX:AOTCacheOutput` training build, then `-XX:AOTCache`; 116 MB file) | **3.45 s** / 32 s / 657 MB | **12.9 s** / 89 s / 1.65 GB |
| C1 only (`-XX:TieredStopAtLevel=1`) | 5.05 s / **12.5 s** / 329 MB | 24.5 s / 43 s / 1.07 GB |
| AOT cache + C1 only + Serial GC | 3.8 s / **11.6 s** / **396 MB** | 25.1 s / 38 s / **756 MB** |

- **The AOT cache cuts a cold build by 33 to 44 %** with no change to the compiler (it stores loaded and linked classes and method profiles, so the JIT starts with the right methods). It has to be built for the exact JDK and classpath: the natural place is `gokt setup` / the toolchain download (one training build of a bundled sample, about 20 s once).
- C1 only cuts CPU by 3x and memory by about a third. For small projects it is as fast; for genki it is 30 % slower. Choosing it by project size is possible but not needed once there is a warm process.

### P-250: the settings that were shipped (measured 2026-12-12 under load)

Measured with `java <options> -cp <install lib> gokotlin.cli.MainKt build --no-cache` while a second agent built on the same machine (load average 6 to 21), so medians of 5 interleaved runs (variants alternate within a round), raw runs in the P-250 completion note. The cache is the shipped one: trained on the sample bundled in the compiler (`cli/src/main/resources/gokotlin/cli/aot-sample`, 104 MB, 15 to 17 s), not on the project. "par" = `-XX:+UseParallelGC`, all with `-XX:MaxMetaspaceSize=512m`.

| Variant (round) | hello wall / CPU / peak RSS | gin_sqlite wall / CPU / peak RSS | genki app wall / CPU / peak RSS |
|---|---|---|---|
| no options, no cache (2) | 6.93 s / 34.2 s / 543 MB | 10.11 s / 60.0 s / 752 MB | 22.57 s / 129 s / 1593 MB |
| cache, G1 (2) | 3.91 s / 29.8 s / 608 MB | 7.35 s / 51.2 s / 780 MB | 16.18 s / 104 s / 1545 MB |
| cache, par `-Xmx2g` (2) | **3.75 s** / 28.4 s / 504 MB | 7.80 s / 55.2 s / 853 MB | 15.73 s / 106 s / 1524 MB |
| cache, par `-Xmx3g` (2) | 3.80 s / 28.9 s / 541 MB | 8.42 s / 54.4 s / 804 MB | 16.58 s / 104 s / 1702 MB |
| no options, no cache (3) | | 9.33 s / 58.9 s / 835 MB | 18.97 s / 123 s / 1537 MB |
| cache, par `-Xmx1g` (3) | | 5.71 s / 46.4 s / 779 MB | 14.43 s / 102 s / 1190 MB |
| **cache, par `-Xmx1536m` (3), shipped** | | 5.79 s / 47.0 s / 796 MB | **14.18 s** / 99.6 s / **1355 MB** |
| cache, par `-Xmx2g` (3) | | 5.70 s / 46.0 s / 796 MB | 14.28 s / 101 s / 1510 MB |
| cache, G1 `-Xmx1500m` (3) | | 5.80 s / 46.1 s / 817 MB | 14.46 s / 100 s / 1170 MB |
| cache, Serial `-Xmx2g` (3) | | 6.05 s / 46.2 s / 636 MB | 16.16 s / 97.5 s / 1071 MB |
| no options, no cache (4) | 6.32 s / 34.5 s / 598 MB | 10.01 s / 59.8 s / 777 MB | 19.72 s / 125 s / 1529 MB |
| cache, par `-Xmx1536m` (4) | 4.91 s / 37.1 s / 579 MB | 5.75 s / 46.5 s / 799 MB | 15.27 s / 101 s / 1352 MB |
| cache, G1 `-Xmx2g` (4) | 5.04 s / 36.4 s / 676 MB | 5.84 s / 46.7 s / 820 MB | 15.07 s / 103 s / 1263 MB |

Round 4 ran at load 9 to 13 (hello's fastest runs: 3.43 to 3.51 s for every cached variant). Earlier rounds (3 runs each, hello-trained cache): C1 only (`-XX:TieredStopAtLevel=1`) 3.79 s / 10.7 s CPU / 336 MB on hello but 24.5 s on genki; `-XX:CICompilerCount=4` 4.73 s on hello. A cache trained on genki itself instead of the bundled sample: genki 16.20 vs 16.68 s, hello 3.61 vs 3.71 s (same round), so the small sample is enough.

- **One-shot compile: `-XX:+UseParallelGC -Xmx1536m -XX:MaxMetaspaceSize=512m` + the cache.** The cache gives 40 to 45 % on hello and 25 to 30 % on genki. The parallel collector is the fastest for a process that ends after one build; the explicit heap limit is what keeps peak RSS at or below the run without options (without it a 31 GB machine gives the JVM 7.75 GB and the parallel collector grows into it: genki 2.0 GB). 1536m is the smallest limit that cost nothing on genki (1g: +0.25 s; the P-249 working set of genki is 0.35 to 0.74 GB). G1 at the same limit is as fast with ~180 MB less RSS on genki but ~70 MB more on small builds; Serial saves memory and costs 2 s on genki. C1 only is not used (genki +30 %).
- **Warm process: G1 `-Xmx2g -XX:MaxMetaspaceSize=512m` + the cache** (ADR-0032 amendment): the first build of a fresh worker 21.2 → 17.6 s on genki, 8.1 → 4.7 s on hello.
- **Where the cache lives and how it is kept valid:** `docs/dialect.md`, "JVM settings and the start-up cache"; ADR-0033 amendment.

## 3. What can move into the native `gokt`

The native `gokt` is gokotlin compiled to Go (ADR-0033, `launcher/`, 7.6 k lines of Kotlin, `gokt/` 16 k lines of Go). It already does `init`, `clean`, `doctor`, `setup`, `add`, `move-root`, JDK and toolchain provisioning, and hands `build` / `run` / `test` / `bind` / `debug` to `java -cp … gokotlin.cli.MainKt`.

| Part | Lines | Depends on the Kotlin compiler? | Into `gokt`? | Gain |
|---|---|---|---|---|
| no-change check (`BuildDigest`, last-build digest) | ~110 + `ProjectLayout` | no | **yes, easy** | a no-op build 0.20 s → ~5 ms, no JVM at all (also for Gradle up-to-date checks) |
| project layout, `gokt.yaml`, dependencies, go.mod sync (`Dependencies`), `go test` args, export packaging | ~2.5 k (`cli/`) | no | **yes, easy** (partly duplicated in `launcher/` already) | fewer round trips; the JVM gets a resolved request |
| bind orchestration (`BindRunner`, `BindingCache`, `GoBindings`: `go list`, `gokt-bind`, cache keys) | ~1.2 k (`driver`) | no (`gokt-bind` is Go already) | **yes, easy** | 14 % of a genki build on a cache hit |
| stub generation (`stubgen`: gokt-bind JSON → Kotlin stubs) | 1.7 k | no (string building) | **yes, medium**; write stubs once per cache key instead of every build | same 14 %; unchanged stubs not regenerated |
| source scan for imports (`SourceNames`, `SourceFacts`) | small | uses a token scan | **yes, with a real Kotlin lexer** (compiler logic reads trees, never regex over Kotlin source) | part of the 14 % |
| Go AST, printer, `gofmt` (`goast`) | 1.4 k | no | possible (go/format in process), only useful if the backend moves too | ~1 % |
| gokotlin lowerings + IrToGo (`backend`) | 21 k | **yes**: 49 of 57 files use Kotlin IR (173 distinct imports) | only together with an own frontend and IR | 12 to 15 % of genki |
| Kotlin frontend (FIR, Fir2Ir, light tree, IntelliJ core) | not ours; `frontend-bridge` uses 162 distinct Kotlin imports | is the Kotlin compiler | **no** (JVM code); only by replacing it | 68 to 83 % |

So everything around the compiler can move into `gokt` with moderate work, and it is 15 to 20 % of a build. The 70 to 85 % that is the Kotlin frontend cannot be "moved"; it can be kept warm, fed less input, made native as a whole (GraalVM), or replaced.

## 4. JVMs today and the target

| Workflow | JVMs today | Target (step 3) | Target (step 5 or 6) |
|---|---|---|---|
| `gokt build` from the shell | 1 per build (cold, 6 to 20 s) | 1 shared compiler daemon, warm | 0 |
| Gradle (`goktBuild`, IDE sync) | Gradle daemon + Kotlin daemon (build scripts) + up to 2 warm workers machine-wide (`-Xmx2g`, RSS up to 2.75 GB each) or a cold JVM per task when no slot is free | Gradle daemon + the same shared compiler daemon (tasks call `gokt`) | Gradle daemon only |
| no-op build | 1 JVM (0.2 s) | none | none |

## 5. Plan

```mermaid
flowchart TB
  s1["1 JVM quick wins<br/>AOT cache, leak fix, heap"] --> s2["2 everything but the compiler into gokt<br/>digest, layout, bind, stubgen"]
  s2 --> s3["3 gokt serve<br/>one warm compiler per user, shared by CLI, Gradle, IDE"]
  s3 --> s4["4 less frontend input<br/>stubs as metadata or pruned, no checkers on stubs"]
  s3 --> s5{"5 spike: native image<br/>of the compiler (Mandrel 25)"}
  s5 -->|works| n["ship gokt-compiler native: no JVM"]
  s5 -->|does not| s6["6 bootstrap: own frontend + IR in gokotlin<br/>(only if zero JVM is a hard goal)"]
```

| Step | What | Effort | Expected effect (from the numbers above) | Risk / decision |
|---|---|---|---|---|
| **1. JVM quick wins** | (a) AOT cache built by `gokt setup` / the toolchain download and by the Gradle plugin, passed as `-XX:AOTCache` (fall back silently when the JDK or classpath differs). (b) Fix the worker leak (Q612): find what holds the 235 MB per build (likely the IntelliJ application environment or FIR caches of Q27; a heap dump of two builds shows it). (c) Set `org.gradle.jvmargs` in the repo and document it. | 3 to 5 days | cold hello 6.2 → 3.5 s, genki 19 → 13 s; warm worker stable at genki size | low; JDK 25 only (already required) |
| **2. Move the shell into `gokt`** | Port the no-change digest, project layout, `gokt.yaml`, go.mod sync, bind orchestration and stub generation (`stubgen`) to the launcher (gokotlin → Go). Stubs are written once per bind-cache key. The JVM side shrinks to "compile these sources with these stubs into gen/" and gets a resolved request. Gradle tasks call `gokt`. | 2 to 4 weeks | no-op build without a JVM (0.2 s → ms); 14 % of genki's build leaves the JVM; the JVM entry point becomes small and stable (good for step 3 and 5) | medium: two implementations must not coexist for long; the launcher becomes the owner of layout logic (ADR-0033 amendment) |
| **3. `gokt serve`** | One compiler daemon per user and toolchain version, started and owned by `gokt` (unix socket in `~/.gokt`, socket permissions as authentication, idle exit, version handshake; `WorkerMain` / `WorkerProtocol` are already the request loop, ADR-0032 follow-up). The CLI, the Gradle plugin and the IDE sync all use it; the per-Gradle-daemon workers and the slot files go away. | 2 to 3 weeks | one JVM on the machine; warm hello 0.9 s, genki 7.5 s; first start uses the AOT cache (3.5 s) | medium: daemon lifecycle and concurrency (FrontendBridge is one-at-a-time, Q27: requests queue); ADR-0032 amendment |
| **4. Less frontend input** | (a) Prune stubs to the declarations reachable from the user's imports (today a transitive package is bound whole). (b) Skip FIR checkers for stub and stdlib files (checkers are ~19 % of all frontend time). (c) Pre-analysed stdlib and stubs as metadata the frontend deserializes lazily (ADR-0032 option C, klib-like). (d) Measure the P-245 second IrToGo pass (IrToGo is 9 % of genki). | (a) 1 to 2 weeks, (b) 1 week spike, (c) 4 to 8 weeks | genki warm 7.5 s towards 3 to 4 s (indication: fewer stubs gave −34 % cold) | (b) and (c) need Kotlin internals in `frontend-bridge` (ADR-0001 list), which change every Kotlin release |
| **5. Spike: native image of the compiler** | Mandrel 25 (`mise` has `mandrel-25.0.5.1`): run the golden suite under the native-image tracing agent to collect reflection, resource and proxy config, then `native-image` the step-2 JVM entry point. ADR-0033 called this "not practical" (reflection, service loading, IntelliJ core) without measuring it. | 1 to 2 weeks, time-boxed | if it works: no JVM, start in ms, no JIT warm-up, RSS likely well below 1.5 GB; peak speed lower than C2 (PGO helps), so genki might be slower than a warm JVM | high uncertainty; a Kotlin update may break the config each release (run the agent in CI of the release script) |
| **6. Bootstrap (own frontend)** | A gokotlin frontend for the dialect, written in gokotlin and compiled into `gokt`: lexer and parser, name resolution, type inference (generics, lambdas, overloads, extensions, smart casts, nullability, `inline`/`reified`, `suspend`), own IR, the 21 k-line backend ported to that IR, Go types read from gokt-bind JSON directly (no Kotlin stubs, which removes the 103 k lines), stdlib checked by the same frontend. | 9 to 18 person-months; agents shorten coding, not the conformance work | the fastest and smallest possible: no JVM, no stub text, Go-speed compiler; genki likely under 1 s | very high: the dialect's promise is "it is Kotlin", and IntelliJ checks the code with the real Kotlin frontend. Every difference in inference or diagnostics between the two is a bug the user sees as "IDE says yes, gokt says no". The 478 goldens and genki are the conformance suite, but Kotlin's inference has a long tail. Needs an ADR overriding ADR-0001. |

### Recommendation

1. Do **steps 1 to 3** now, in that order. Together they give the owner's target for daily work: one JVM on the machine, owned by `gokt` and shared by Gradle, the CLI and the IDE; no JVM for a no-op build; cold builds about 40 % faster through the AOT cache; warm builds 0.9 s (hello) and 7.5 s (genki); bounded memory once the leak is fixed.
2. Run the **step-5 spike** after step 2, when the JVM entry point is small. It is the only path to "no JVM" that keeps the real Kotlin frontend.
3. Do **step 4a and 4b** for large projects; 4c only if genki-sized projects still take too long warm.
4. Treat **step 6** as a separate product decision, not a performance ticket: it trades Kotlin fidelity for speed. Revisit it only if step 5 fails and zero JVM is a hard requirement.

## 6. Findings recorded

- Q612: warm worker leak (≈ 235 MB per genki build; OOM at `-Xmx2g` on the second genki-app build).
- Q617: re-measure the P-250 settings on a quiet machine (hello ≤ 3.8 s and genki ≤ 13.5 s with the cache trained on the bundled sample).
- ADR-0033's statement that a native image of the compiler is not practical was never measured (step 5).

**Results (2026-12-12):** before/after on genki in [2026-12-benchmark-before-after.md](2026-12-benchmark-before-after.md).
