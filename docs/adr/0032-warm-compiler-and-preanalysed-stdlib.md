# 0032 · Cold-start cost: a warm compiler JVM, or a pre-analysed stdlib

## Status

Accepted (owner 2026-12-03: D first, as a persistent Gradle worker; C not now)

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
- Memory rule: `-Xmx2g`; after a request the process collects when more than 60 % of the heap is used and asks to be replaced if it still is; and the plugin replaces it after 200 builds. A process that dies, breaks the protocol or cannot start is dropped and the task runs `gokt` in a JVM of its own (the warm process is an optimisation that cannot fail a build).
- `goktRun` and `goktDebug` keep `javaexec`: they run a program on the terminal. `-Pgokotlin.worker=false` switches everything back to `javaexec`.
- The compiler JVM is the JVM of the Gradle daemon (JDK 25, Q225 unchanged).

Measured with `scripts/bench-gradle-worker.sh` (hello world project from `gokt init --local-rt`, one Gradle daemon, a `.kt` edit before every run, median of 5, wall time of the whole `./gradlew goktBuild`, Gradle's own overhead included): **5.88 s** with a JVM per task, **1.63 s** with the warm process.

## Follow-up for P-51 (not done here)

A `gokt serve` per-user daemon (owner decision 2, option a) would give the shell CLI and the native launcher the same warm compiler: `WorkerMain` and `WorkerProtocol` are already the request loop of such a daemon (a pipe today, a unix socket there, with the key, idle exit and replacement rules above, plus authentication of the socket). Not built: no CLI daemon in P-49.

## Consequences (if D)

- `FrontendBridge` stays one-at-a-time (Q27): the worker queues requests.
- No change to generated output; the goldens stay the check.

## Alternatives rejected so far

- File-level incremental compilation: FIR and Fir2Ir are whole-module, inlining crosses files and Go packages are per Kotlin package; the deterministic-output rule (DoD 6) makes partial output unattractive.
- Kotlin's Build Tools API incremental compilation: serves the JVM backend, not a custom FIR-to-Go pipeline.
