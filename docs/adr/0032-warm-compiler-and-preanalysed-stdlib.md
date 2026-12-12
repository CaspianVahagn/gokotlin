# 0032 · Cold-start cost: a warm compiler JVM, or a pre-analysed stdlib

## Status

Accepted (owner 2026-12-03: D first, as a persistent Gradle worker; C not now). Amended P-254 (2026-12-12): the per-Gradle-daemon worker is **superseded** by `gokt serve`, one compiler daemon per user and toolchain owned by the native `gokt` (section "Amended in P-254" at the end)

## Date

2026-12-03

## Context

Measured on 2026-12-03 (commands and table in `tickets/done/P-04-incremental-builds.md`): a hello-world `gokt build` is 4.5 s to 5.0 s, `tests/e2e/gin_sqlite` 8.3 s with a warm binding cache and nothing changed. About 80 % of a build is the Kotlin frontend (FIR resolve 39 %, checkers 25 %, Fir2Ir 14 %) over the stdlib (53 files, 5.7 k lines) and the Go binding stubs (gin_sqlite: 31 files, 35 k lines); the backend is 4 %. The golden runner compiles 249 cases serially in one JVM in 1 min 43 s total, every case re-analysing the stdlib, so a **warm** JVM analyses the stdlib in well under 0.4 s: most of the cost is the cold JVM (class loading, JIT), not the stdlib size.

ADR-0001 decided to compile the stdlib from source into the same FIR module (`-Xstdlib-compilation`) and keep a klib for later; Q23 and Q27 record the cost and the process-global environment.

## Spike (P-49 step 1, 2026-12-03)

`compiler/driver` test `WarmCompileBench` (`GOKT_WARM_BENCH=20 ./gradlew :compiler:driver:test --tests '*WarmCompileBench*' -i`) compiles one case 20 times in one JVM (JDK 25, wall time of an iteration, the stdlib is analysed every time):

| Series | Iteration 1 (cold JVM) | Iteration 2 | Median of 6..20 |
|---|---|---|---|
| frontend of the empty `fun main() {}` (the stdlib alone, 53 files) | 6.0 s | 2.1 s | 0.48 s |
| frontend of golden `fib` | 0.43 s (JIT already warm from the series above) | 0.39 s | 0.37 s |
| `Driver.compile` of `fib` (frontend, lowerings, Go, gofmt, write) | 0.68 s | 0.51 s | 0.37 s |
| `Driver.compile` of `go_transitive` (net/http, 17 stub files, 13.8 k lines) | 1.15 s | 0.88 s | 0.66 s |

- A warm JVM compiles a stdlib-only program in **about 0.37 s** instead of the 4.5 s of a cold CLI start: the cold cost is the JVM (class loading, interpreter, JIT), the first iteration alone is 6.0 s in a loaded test JVM. Iterations 2 to 5 are still warming up (2.1 s, 1.1 s, 1.0 s, 0.84 s); the steady state starts at about iteration 8.
- The stdlib is almost all of a hello world: the frontend of an empty program is the same as that of `fib` within noise. 13.8 k lines of Go stubs add about 0.3 s warm (0.66 s against 0.37 s), so the stub volume of `gin_sqlite` (35 k lines) costs about 0.7 s warm against the 3.5 s that P-04 measured cold.
- FIR resolve plus checkers are about 80 % of a warm iteration, Fir2Ir about 15 %, the rest 5 %. The checker share on stdlib and stub files against user files could not be measured: the checker pass has no per-file switch in the public pipeline functions (`buildResolveAndCheckFirViaLightTree`); skipping it for non-user files needs frontend-bridge internals and stays a separate idea behind the warm JVM, which already removes most of the cost.
- Memory: the heap in use after the series and a collection was 17 MB; 80 compilations in one JVM show no growth that matters (the IntelliJ application environment is created once, Q27). The golden runner (249 cases in one JVM, 1 min 43 s) says the same at larger scale.

## Options

| | Removes | Kotlin internals | Risk |
|---|---|---|---|
| D. Warm compiler JVM: a persistent Gradle worker, or `gokt serve` | JVM start and JIT warm-up for every build after the first | none new | lifecycle (idle exit, version handshake), memory across builds (Q27: the IntelliJ application environment is created once and never disposed) |
| C. Pre-analysed stdlib (and per-package binding stubs) as a klib-like dependency | the analysis work itself, also on a cold JVM | klib metadata serializer, `FirKLibDeserializedSymbolProvider`, IR linker, builtins from the klib, `-Xklib-ir-inliner`; all inside `frontend-bridge`, but a new IR shape for the backend (stdlib bodies arrive deserialized and pre-inlined) | L; every Kotlin release can change these APIs; `FrontendResult.stdlibFiles` and the stdlib-specific lowerings change |
| Skip checkers for stdlib/stub files | up to about a fifth of a build | per-file checker filtering, no public API for it | M, uncertain; needs the step-1 spike |

## Decision

Decided (owner 2026-12-03): D first, scoped to the Gradle plugin (persistent worker); C only when a cold CLI start still hurts afterwards. Reasoning and the decision table are in P-04 (owner decision 1) and P-49 (owner decisions 1 and 2).

## Implementation (P-49, 2026-12-03)

The owner chose "a persistent worker inside the Gradle plugin". **The Gradle Worker API cannot be that:** `WorkerExecutor.processIsolation` creates its processes with `KeepAliveMode.SESSION` (hard-coded in `DefaultWorkerExecutor`; `StopSessionScopedWorkers` stops them when the build ends); only Gradle's own compilers use `KeepAliveMode.DAEMON`, an internal class. The first implementation with the Worker API was measured in a TestKit test: a new worker process for every build, the same cost as `javaexec` plus 0.2 s. So the plugin owns the process itself, which is what the decision asked for in spirit (the Gradle plugin owns the lifecycle, no CLI daemon, no socket):

- `gokotlin.cli.WorkerMain` is a compiler JVM that reads requests from stdin and writes frames to stdout (`WorkerProtocol`, one source file compiled into the driver and the plugin; no port, no file, no authentication to get wrong). The plugin (`WarmCompilers`) starts it as a child of the Gradle daemon and keeps it in a static map, which lives as long as the plugin's class loader, that is the Gradle daemon; it ends on end of input (the daemon is gone), at JVM exit, after 15 idle minutes, or when replaced.
- Key of a process: Java executable, heap and the toolchain jars (path, size, time). Another toolchain or version is another process: the version handshake is the key (and the hello frame carries the gokt version). At most two processes, the least recently used is stopped.
- Q27: requests to one process are serialized; every request carries its working directory and the whole environment of the Gradle build, which `Gokt.build`, `GoBindings`, `BindRunner`, `BindingCache`, `BuildDigest` and `Gofmt` use for `GOKT_BIND`, `GOKT_BIND_DIR`, `GOKT_BIND_TRANSITIVE`, `PATH` and the Go environment (Q36), the environment of the worker process is never read (`ToolEnv`); a project's settings come from its `gokt.yaml`. Tests: `WorkerMainTest` (a process started with `GOKT_BIND_TRANSITIVE=0` builds with transitive binding because its request says nothing; two projects with different `gokt.yaml`; error exit codes; the no-op skip) and TestKit (two projects in one Gradle run with `--parallel`, one process, each its own `gen/`; a build with another environment in the same process).
- Memory rule (P-188 adds a machine-wide cap, below): `-Xmx2g`; after a request the process collects when more than 60 % of the heap is used and asks to be replaced if it still is; and the plugin replaces it after 200 builds. A process that dies, breaks the protocol or cannot start is dropped and the task runs `gokt` in a JVM of its own (the warm process is an optimisation that cannot fail a build).
- `goktRun` and `goktDebug` keep `javaexec`: they run a program on the terminal. `-Pgokotlin.worker=false` switches everything back to `javaexec`.
- The compiler JVM is the JVM of the Gradle daemon (JDK 25, Q225 unchanged).

Measured with `scripts/bench-gradle-worker.sh` (hello world project from `gokt init --local-rt`, one Gradle daemon, a `.kt` edit before every run, median of 5, wall time of the whole `./gradlew goktBuild`, Gradle's own overhead included): **5.88 s** with a JVM per task, **1.63 s** with the warm process.

## Amended in P-188 (2026-12-11): a machine-wide budget for the warm processes, and no rewrites of unchanged IDE files

**Why.** On 2026-12-10 the owner's machine (31 GB) thrashed and needed a hard reset while four agents built four worktrees and IntelliJ ran `goktSync` for genki. Nothing bounded the warm processes across processes: every Gradle daemon (each worktree, each IDE, each TestKit run) kept up to two of them, each with `-Xmx2g`, for 15 idle minutes, next to its Kotlin daemon (TestKit: `-Xmx3g`).

**Measured** (JDK 25, `ps -o rss`, `jcmd GC.heap_info`; commands in `tickets/done/P-188-warm-worker-memory-budget.md`):

| Warm process (`-Xmx2g`) | RSS |
|---|---|
| TestKit sample (`tests/plugin/sample`), after its first `goktSync` (2 requests) / after 12 requests | 0.50 GB / 0.69 GB |
| `tests/e2e/bubbletea_showcase` (39 k lines of stubs), after 2 / 12 requests | 0.78 GB / 1.69 GB |
| genki (three projects, one daemon), after 15 requests | 2.75 GB (heap committed 2.0 GB, 1.16 GB live after a full collection) |

The RSS of a process is its committed heap plus about 0.5 to 0.75 GB outside the heap (metaspace 66 MB, code cache 70 MB, the rest native memory of the compiler); the heap grows towards `-Xmx` and does not shrink while the process is idle (a full collection, G1's periodic collection and `MALLOC_ARENA_MAX=2` were tried, none returned memory that mattered). With `-Xmx1g` the bubbletea process asked to be replaced after 13 requests (the 60 % rule), and genki holds 1.16 GB live: **the heap stays `2g`**; the bound is the number of processes.

**Decision.**

- **At most `gokotlin.worker.maxProcesses` warm processes (default 2) in all Gradle daemons of the user together**, so the default is about 2 x 2.75 GB = 5.5 GB in the worst case (1 to 3.5 GB typical). The per-daemon limit of 2 stays.
- **Slots are OS file locks in `~/.gokt/workers`** (`slot-0.lock` .. `slot-<n-1>.lock`; `-Pgokotlin.worker.slotDir` moves them, the TestKit tests use a directory of their own). `~/.gokt` is gokotlin's per-user directory already (the native launcher, ADR-0033): every daemon of the user, whatever its environment, finds the same directory. `$XDG_RUNTIME_DIR` exists on systemd Linux only and is unset in some environments (two daemons could see two directories); `java.io.tmpdir` is shared between users, differs per JVM setting and gets cleaned.
- **The warm process holds its own slot, not the Gradle daemon.** `WorkerMain` takes the first free slot before its hello (`FileChannel.tryLock`) and keeps the channel open until it ends; with every slot taken it exits with code 75 (`WorkerProtocol.NO_SLOT`) after about 70 ms, before it loads the compiler (the only cost of a full machine; such a short-lived JVM is the one `WorkerMain` beyond the limit that `ps` can catch, the tests count processes that live 2 s or more). So a held slot *is* a live warm process: the OS releases it however the process ends (idle time, crash, `kill -9` of the process, or the end of its daemon: the pipe closes and the process halts at once). Held by the daemon, a slot would outlive a dead or idled-out worker until the daemon noticed, and it would be fragile: a POSIX lock belongs to the process and closing *any* channel of the file drops it (checked on this JDK), so a daemon with two class loaders of the plugin could release a slot of one class loader by probing it from the other.
- **No free slot: the task runs `gokt` in a JVM of its own at once, no wait.** A slot is held for the life of a process (up to its idle time), not for one build, so a wait would mostly run out and then start the JVM anyway. Before that the daemon gives up its own least recently used warm process when it has one (another toolchain), as the per-daemon limit did. The JVM of its own gets `-Xmx` of `gokotlin.worker.maxHeap` (it had the JVM default, a quarter of the RAM) and ends with the task, so the memory beyond the slots is bounded by the builds that run at that moment. The build says so on the console (`all 2 warm compiler slots of this machine are in use (...); this task runs gokt in a JVM of its own`). The warm process still cannot fail a build.
- Compatibility: the slot directory and the limit are two more arguments of `WorkerMain`; a toolchain or a plugin from before P-188 takes no slot, so its warm processes are not counted (Q533). Plugin and toolchain move in lockstep (T24).
- `gokotlin.worker.idleMinutes` default 15 -> **10**: an idle process keeps its full RSS and, now, a slot that another daemon could use; 10 minutes still cover an edit-build loop.
- TestKit (`GokotlinPluginTest`): `-Pgokotlin.worker.idleMinutes=1`, a slot directory per test run, Kotlin daemon `-Xmx768m` instead of `-Xmx3g` (512m passed the probe tests too).

**No rewrites of unchanged IDE files.** `build/gokt/bindings`, `build/gokt/stdlib` and `gen/` are source roots of IntelliJ (`GoktSyncRunner`), and a rewritten file is indexed again even when its bytes are the same: genki had 87 + 88 + 87 stubs, all of `gen/` (34 + 37 + 35 files) and, after a new toolchain, 3 x 62 stdlib files rewritten by one `goktSync` after a comment edit. The writers now compare the bytes and write only a changed file, and remove the files that are no longer generated afterwards (`OutputFiles`, a source file shared by the driver and the plugin like `WorkerProtocol`): the stubs (`StubGenerator`, the `gokotlin-ext` sources), `gen/` (`gokt build` no longer deletes it before the compile; the Go files, `.gokt-marks` and the `@GoEmbed` copies are written file by file and the rest is pruned; a failed build still removes `gen/`), and `goktStdlib` (its own extraction instead of Gradle's `sync`, which copies every file). `gokt build` compiles with the stubs of the sources alone (P-173); when the tests bind more, those stubs now go to `build/gokt/compile-stubs` instead of being written to the IDE's directory and replaced by the full set right after. A second `goktSync`, `goktSync --rerun-tasks` and a sync after an edit that changes no output now touch no file there (TestKit test; genki by hand: 0 files).

## Amended in P-249 (2026-12-12): no heap growth across builds; the memory rules re-checked

**The leak (Q612, Q532).** A warm process kept every build: the heap in use after a full collection grew by about 240 MB per genki build, and with the plugin's `-Xmx2g` the ninth build of genki's app and root alternately died with `OutOfMemoryError`. The 1.16 GB "live" of the P-188 table above was this leak, not the working set. The retaining path (JFR `OldObjectSample` with `path-to-gc-roots=true`; all 121 sampled old objects of the builds had it):

`HoistedNames.original` (a static `IdentityHashMap<IrVariable, Name>` of the backend, P-138) -> an `IrVariable` of the user's code -> its parent `IrFunction` -> `IrFile` -> `IrModuleFragment` -> every `IrFile` -> `FirMetadataSource.File` -> `FirFile` -> `KtLightSourceElement` -> `PsiBuilderImpl` (its token arrays and markers): the whole IR, FIR and light tree of the build, stdlib and binding stubs included. The map removed a local only when it gave the local its old name back; the locals that kept the name of their `val` (the usual case) stayed in it for the life of the process.

The fix: `HoistedNames` holds its locals weakly (`WeakHashMap`, IR elements compare by identity), like the two other process-wide registries of the backend, `FusedLocals` and `NestedClasses` (Q190). Nothing else holds a build: the IntelliJ application and project environment that `Pipeline.environmentReady` creates once do not grow, and the per-request sessions, configurations and IR become garbage when the request ends. No Kotlin compiler internals were touched (ADR-0001 unchanged).

**Measured** (genki copy, one `WorkerMain`, `gokt build --no-cache` of `app` and the root alternately, `jcmd GC.run` then `GC.heap_info` after each build; the machine was shared with another build, so wall times vary by about 2 s):

| Build | 1 (app) | 2 (root) | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 20 |
|---|---|---|---|---|---|---|---|---|---|---|
| before, `-Xmx2g`: live after a full GC | 262 MB | 500 MB | 747 MB | 986 MB | 1233 MB | 1472 MB | 1719 MB | 1959 MB | `OutOfMemoryError` | |
| before: wall time | 25.8 s | 12.0 s | 9.8 s | 8.0 s | 9.0 s | 7.4 s | 9.3 s | 20.3 s | | |
| after, `-Xmx2g`: live after a full GC | 14 MB | 14 MB | 14 MB | 14 MB | 14 MB | 14 MB | 14 MB | 14 MB | 14 MB | 14 MB |
| after: wall time | 29.7 s | 14.7 s | 10.8 s | 7.9 s | 7.7 s | 6.5 s | 7.5 s | 6.7 s | 9.5 s | 8.1 s |

After the fix the heap in use right after a build, before any collection, is 0.35 to 0.74 GB; with `-Xmx1g` and `-Xmx512m` the same series builds as well (6 builds each, all exit 0, 14 MB live; from the third build on 8.4 to 11.4 s at `1g` and 8.4 to 10.5 s at `512m`, against 6.5 to 10.8 s at `2g`, on the shared machine). `compiler/driver` `WarmHeapTest` compiles eight golden cases (two of them failing compiles) eight times in one JVM and fails when the live heap grows by more than 2 MB per round (before the fix: 17 MB per round). It takes about 40 s, so it is its own task, `./gradlew :compiler:driver:leakTest`, run by `releaseDryRun` and not by `test` / `check`.

**The memory rules, re-checked against these numbers:**

- `-Xmx2g`: kept here. A genki build needs less than 512 MB, so `1g` would do and would bound the RSS of an idle process lower (G1 does not give committed heap back, P-188); the heap and GC settings of every compiler JVM are P-250's, which re-measures them now that the live set is flat.
- 60 % rule (collect when more than 60 % of the heap is in use after a request, retire when it still is): kept as a safety net. It no longer fires for genki (at most 0.74 GB of 1.2 GB before a collection, 14 MB after one); it bounds a future leak, which would otherwise end in an `OutOfMemoryError` (Q531).
- Replacement after 200 builds: kept as a safety net, at the price of one cold start (about 25 s for genki) per 200 builds. Twenty builds showed no growth at all, so the number does not need to be lower.

## Follow-up for P-51 (not done here; done in P-254, below)

A `gokt serve` per-user daemon (owner decision 2, option a) would give the shell CLI and the native launcher the same warm compiler: `WorkerMain` and `WorkerProtocol` are already the request loop of such a daemon (a pipe today, a unix socket there, with the key, idle exit and replacement rules above, plus authentication of the socket). Not built: no CLI daemon in P-49.

## Consequences (if D)

- `FrontendBridge` stays one-at-a-time (Q27): the worker queues requests.
- No change to generated output; the goldens stay the check.

## Alternatives rejected so far

- File-level incremental compilation: FIR and Fir2Ir are whole-module, inlining crosses files and Go packages are per Kotlin package; the deterministic-output rule (DoD 6) makes partial output unattractive.
- Kotlin's Build Tools API incremental compilation: serves the JVM backend, not a custom FIR-to-Go pipeline.

## Amended in P-250 (2026-12-12): JVM options and the start-up cache of the warm process and of the JVM of its own

**What changed.** The warm process starts as `java -Xmx<gokotlin.worker.maxHeap> -XX:MaxMetaspaceSize=512m [cache options] -cp <toolchain> gokotlin.cli.WorkerMain ...` (`CompilerJvm.forWorker`), the `javaexec` of a task as `java -XX:+UseParallelGC -Xmx1536m -XX:MaxMetaspaceSize=512m [cache options] [GOKT_JVM_OPTS]` (`CompilerJvm.forOneShot`; a command that the warm process would have run takes the worker's heap there, as P-188 decided). `CompilerJvm` is a source file shared by the driver and the plugin, like `WorkerProtocol`. The cache options name the toolchain's JDK 25 AOT cache in `~/.gokt/aot` (`$GOKT_HOME/aot`; one file per Java executable and class path, the same file for the warm process and the `javaexec` of one daemon) and pass it when it exists; the worker creates a missing one in the background after its first request, a `javaexec` compiler after its command (`gokotlin.cli.AotCache`, `docs/dialect.md` "JVM settings and the start-up cache"). The worker's key is unchanged: a cache that appears later is used by the next process, not by a running one.

**Measured** (P-250 completion note; the P-249 leak fix applied for these runs; genki app, 6 builds in one worker, under the load of a second agent on the machine):

| Worker | 1st build | builds 4 to 6 | peak RSS |
|---|---|---|---|
| `-Xmx2g`, no cache | 21.2 s | 7.8 to 9.0 s | 1.84 GB |
| `-Xmx2g`, cache | 17.6 s | 7.9 to 8.8 s | 1.61 GB |
| `-Xmx1536m`, cache | 18.1 s | 6.9 to 9.0 s | 1.70 GB |
| `-Xmx1g`, cache | 17.9 s | 8.8 to 8.9 s | 1.21 GB |

A hello world's first build in a fresh worker: 8.1 s without the cache, 4.7 s with it.

**Decision.** The worker keeps G1 (it gives memory back while the process idles, which the parallel collector does not) and `gokotlin.worker.maxHeap` stays `2g`: with the leak fixed (P-249) genki works in 1 GB at about 0.5 s more per build and 0.4 GB less RSS, but 1536m saved nothing measurable, and a heap that is too small for a larger project fails the build in the fallback JVM too (it takes the worker's heap). On a small machine `gokotlin.worker.maxHeap=1g` is the measured lower setting. The metaspace limit (512 MB against 62 to 71 MB used) only bounds a runaway. G1's periodic collection for the idle worker was not added: ADR-0032 (P-188) found that it returns no memory that matters, and the steady heap after the P-249 fix is 14 MB live after a collection; to be measured again with `gokt serve` (P-254), where one process idles for long.

## Amended in P-254 (2026-12-12): `gokt serve`, one compiler daemon per user and toolchain; the per-Gradle-daemon worker is superseded

**Why.** After P-252c every front end runs the native `gokt`, which resolves, binds and decides; only the compile is on the JVM. Two warm processes were left: the plugin's worker per Gradle daemon (P-49, capped machine-wide by P-188's slots) and none at all for the shell, whose every build paid a cold JVM. The owner's goal (research note `docs/research/2026-12-compiler-cost-and-bootstrap.md`, step 3): one compiler JVM on the machine per toolchain, shared by the shell, Gradle and the IDE.

**Decision.**

```mermaid
sequenceDiagram
  participant C as caller (shell, Gradle task, IDE sync = goktSync)
  participant N as native gokt
  participant D as compiler daemon (ServeMain, one per user and toolchain)
  C->>N: gokt build | run | test | debug | export | api-*
  N->>N: resolve, bind, digest (nothing to do: no compile, no daemon)
  N->>D: connect ~/.gokt/serve/<key>.sock (none answers: start it, wait for the socket)
  N->>D: gokt-serve 1 <token> compile <identity> <format> <request>, env
  D-->>N: queued <n> (optional), start <pid> <build>
  N->>D: go
  D->>D: CompileMain.run(request) with the request's environment (one at a time, Q27)
  D-->>N: out / err frames, exit <code>
  N->>N: response, record, go.mod completion, tail
  Note over N,D: no answer in 10 s, refuse, busy > GOKT_SERVE_WAIT, or the connection ends before exit: N compiles in a JVM of its own (never a failed build)
```

- **Owner and lifetime.** The native `gokt` starts the daemon (`java <options> -cp <toolchain> gokotlin.cli.ServeMain <dir> <key> <idle> <restartAfter>`, output to `<key>.log`) when no daemon answers, and every later `gokt` of the user with the same toolchain talks to it. The daemon is no child of any Gradle daemon or terminal session in effect: it ignores SIGINT and SIGHUP (a JVM cannot `setsid`, and the launcher is built for Windows too, so no `SysProcAttr`), its stdio is the log file, and the `gokt` that started it does not wait for it. It ends after `GOKT_SERVE_IDLE_MINUTES` (default 10, as P-188 chose for the worker: an idle daemon keeps its RSS), on `gokt serve --stop`, and by the rules below.
- **Key and version handshake.** One daemon per **toolchain identity**: a hash of the names and sizes of the class path's jars (`ServeMain.identity`, launcher `serveIdentity`), not their paths, so the same release in the Gradle cache, in `~/.gokt/jars` and in an installed distribution is one daemon (P-49's key had the paths, which made the shell and Gradle two). The socket is `<key>.sock`; every compile names the identity and the request format, and the daemon refuses another one (`refuse identity|format`, the compile then runs in a JVM of its own). The exchange has its own version (protocol 1; `refuse protocol 1` for another). A **toolchain upgraded in place** (same names and sizes, new jars: a rebuilt distribution, a re-download) is seen by the daemon itself: it compares the size and time of its jars every 2 s while idle and before each compile, and retires when they changed (a JVM whose jars change under it can fail at the next class it loads). A new version is another identity, so another daemon; the old one ends after its idle time.
- **Authentication.** The serve directory (`~/.gokt/serve`, `$GOKT_HOME/serve`, `GOKT_SERVE_DIR`) is 0700, the unix socket 0600, and every connection's first line names a random token from `<key>.token` (0600), rewritten by each daemon at its start; a wrong token is closed without an answer. **Windows:** AF_UNIX as well (Windows 10 1803 and later; JDK 16+ and Go support it), where the mode bits do not guard and the token in the user's profile (whose ACL is the user's) does. Decided over loopback TCP plus a token file: one transport for every OS, no port. Not tested on Windows (no Windows machine in the POC, Q651).
- **One daemon per key** by construction: it holds an OS file lock on `<key>.lock` while it lives (as P-188's slots did). Two `gokt` that find no daemon at the same moment both start one; the second JVM finds the lock held and exits with 75 before it loads the compiler (well under a second, no compiler classes loaded), and both `gokt` connect to the first. A retiring daemon releases the lock within moments; a new one waits up to 10 s for it.
- **Queue (Q27).** One compile at a time; a request that arrives during another gets `queued <ahead>`. **Busy:** a `gokt` that waited longer than `GOKT_SERVE_WAIT` seconds (default 120) gives up and compiles in a JVM of its own. So that the two never write the same `gen/`, the daemon says `start` and compiles only after the client's `go`; a client that gave up has closed the connection, and the daemon drops that request.
- **Never a failed build.** A daemon that cannot start (no socket within 20 s, an early exit other than 75, a socket path longer than 103 bytes), does not answer within 10 s, refuses, is busy too long, or whose connection ends before `exit` (killed, crashed, out of memory) costs a one-shot JVM (P-250 options) for that compile, never the build. `retry` (it retires before this compile) makes the `gokt` start a new daemon (up to three attempts). **Q531 resolved:** an `OutOfMemoryError` in a compile ends the connection without an exit code, so the compile runs again in a JVM of its own instead of failing with exit 2.
- **Memory (P-249 rules, now for one process).** `-Xmx` is `GOKT_SERVE_HEAP` (default `2g`, the plugin's `gokotlin.worker.maxHeap`), G1, `-XX:MaxMetaspaceSize=512m`, the start-up cache of P-250, then `GOKT_JVM_OPTS`. After each compile: more than 60 % of the heap in use after a collection, more than `GOKT_SERVE_RESTART_AFTER` builds (default 200), or a resident size above the heap limit plus 1 GiB (`RSS_HEADROOM`, Linux, from `/proc/self/status`; 3 GiB with the default heap) retire the daemon; the next `gokt` starts a fresh one. The ceiling is P-188's measured RSS of a full worker (2.75 GB at `2g`) with headroom.
- **Gradle plugin.** The tasks run the native `gokt` without a compile server (ADR-0033, amendment P-254); `WarmCompilers`, `WorkerMain`, `WorkerSlots`, `WorkerProtocol` and the slot files `~/.gokt/workers` are removed, with `gokotlin.worker.maxProcesses` and `gokotlin.worker.slotDir`. `gokotlin.worker=false` is `GOKT_SERVE=off`; `maxHeap`, `idleMinutes`, `restartAfter` are the settings of a daemon that a task starts. `goktRun` and `goktDebug` run the program through the native `gokt` on the task's terminal as before. P-188's machine-wide budget is now structural: one JVM per toolchain, whatever the number of Gradle daemons.
- **`gokt-jvm`** keeps compiling in its own JVM (its `CompileServer`, P-252c): it is a JVM already, and the cli tests and the e2e runner embed it (ADR-0033, amendment P-254).

**Measured** (2026-12-12, this machine, shared with another agent's Gradle builds, load 5-10; the native `gokt` of the checkout, the installed distribution as toolchain, `gokt build --no-cache`, wall clock of the whole command; driver `/tmp/p254/mix.sh` style: builds of genki `app`, genki root and a hello world in turn):

| | wall |
|---|---|
| hello, first build, daemon starts without a start-up cache | 6.6-7.1 s |
| hello, daemon starts from the cache, first compile | 3.8 s |
| hello, one-shot JVM with the cache (`GOKT_SERVE=off`) | 4.1-5.0 s |
| hello, warm (32 builds over two runs) | median 0.81 s (0.78-1.04 s); 0.83-1.16 s at load 8-10. Of it 0.33 s are the native `gokt` before the compile (Q635, Q653) |
| genki `app`, warm (16 builds) | median 7.0 s (6.7-9.4 s) |
| genki root, warm (16 builds) | median 6.1 s (5.8-7.3 s) |
| P-249's warm genki builds (the worker, builds 3-20) | 6.5-10.8 s, median 7.9 s |

Resident size of the daemon (`VmRSS`), default `-Xmx2g`: 1.58-1.81 GB over the 47 builds of the first mixed run (83 builds of that daemon in all); a second run of 50 mixed builds on one daemon (while `launcherCheck` ran beside it, so the walls were 10-20 % longer: hello median 1.03 s, `app` 8.4 s, root 7.5 s): 1.52-1.76 GB, **1691 MB after build 50** (`heap 358 MB used of 938 MB committed`). The ceiling (3072 MB) was never reached, nor the 60 % heap rule (`gokt serve --status` after 83 builds: 599 MB used of 904 MB committed). The first mixed run ended at build 47 by design: a rebuild of the distribution (another `:cli:test`) changed the jars, the daemon retired (`retiring: the toolchain jars changed`) and the next build started the daemon of the new identity.

**Tests.** `cli` `ServeTest` (the real client, the native `gokt` of the checkout, against the installed distribution): three builds and a `gokt serve` at once share one daemon that lives (one JVM of 2 s or more), the serve files' modes, `restartAfter`; `kill -9` of the daemon in the middle of a compile (the build succeeds in a JVM of its own, the stale socket is replaced by the next daemon); jars replaced in place (the daemon retires, a new one compiles) and another toolchain (a daemon of its own; `--status` lists two, `--stop` ends both); two users (two `GOKT_HOME`s: two daemons; a connection with another token gets no answer, another protocol is refused); `GOKT_SERVE_WAIT` (the waiting build compiles in a JVM of its own, the daemon does not compile it later) and `GOKT_SERVE=off`. "Two users on one machine" is tested as two `GOKT_HOME`s of one OS user, which is what the code distinguishes (the directory and the token); the OS permission check itself (another uid cannot open a 0600 socket in a 0700 directory) is the kernel's. Plugin TestKit: the IDE sync (`goktSync`) in one Gradle daemon, `goktBuild` in a second and `gokt build` in a shell at the same time are compiled by one daemon and the machine runs one compiler JVM; the daemon outlives a Gradle daemon killed with `kill -9` and serves the other; the same toolchain in another directory is the same daemon, another toolchain another one; `restartAfter`; two projects with different settings and environments in one build. `launcherCheck` step 4 checks that the launcher's build compiled in a daemon, step 5 that a daemon started after the cache exists starts from it.
