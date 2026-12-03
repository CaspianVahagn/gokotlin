# P-49 · Cold-start cost: warm JVM or pre-analysed stdlib (split from P-04)

| Field | Value |
|---|---|
| Stage / WP | S8 (plan S8.2) |
| Depends on | P-04 (measurement script, no-op skip); **owner decision 1** of P-04 |
| Route | research → scout; design in ADR-0032 (Proposed) |
| Spec | ADR-0032, ADR-0001, docs/research/2026-12-kotlin-compiler-embedding.md ("(a) klib" row), Q23 Q27 |

## Goal
A first build of a hello-world project costs well under 2 s instead of 4.5 s (CLI) and a Gradle edit-build loop does not pay a cold JVM per task.

## Scope
- step 1 (research, throwaway, first deliverable): measure warm in-process analysis in `compiler/driver` (a main that compiles the hello case 20 times in one JVM, per-iteration wall time and the stdlib's share), and the cost of the FIR checker pass on stdlib/stub files against user files; record numbers in ADR-0032
- in, route D (a warm JVM): `gokt serve` (unix-socket daemon, idle timeout, version handshake: a daemon of another compiler version exits and is replaced), `gokt build` talks to it if present and falls back to in-process; the Gradle plugin starts and reuses it (`javaexec` becomes a client call); Q27: requests are queued, the `FrontendBridge` stays one-at-a-time, the environment is created once; memory ceiling and a restart after N builds
- in, route C (pre-analysed stdlib): a klib-like artifact of the stdlib built at gokotlin build time and a user session that takes it as a dependency; per binding package klibs keyed like the binding cache (see ADR-0032)
- out: file-level incremental recompilation (P-04 option F)

## Acceptance criteria
- [x] ADR-0032 accepted (owner decision 1 of P-04 made; amended with the spike numbers and the implementation)
- [x] hello build with a warm compiler (Gradle edit-build loop, `scripts/bench-gradle-worker.sh`): 5.88 s to 1.63 s; the cold CLI and the klib route are out of scope by owner decision (D only, no CLI daemon); numbers in the completion note
- [x] goldens byte-identical to today (DoD 6; the stdlib inlining output must not change): `goldenTest` green, no golden file touched by this ticket; a TestKit and a `WorkerMainTest` case compare warm and one-shot `gen/` byte for byte
- [x] a stale daemon never serves a build for another compiler version or another project's `GOKT_BIND`: the process key is the toolchain jars, a request carries its own environment and directory (tests below)
- [x] Q23 and Q27 dispositioned; Definition of Done (CLAUDE.md) satisfied

## Open decisions (owner)

**Owner decisions 2026-12-03:** #1 = D (warm compiler JVM) first, C (pre-analysed stdlib) not now. #2 = (c) a persistent worker inside the Gradle plugin first; revisit (a) a per-user daemon together with P-51.
| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | Route | D (daemon / persistent worker), C (klib), both | see P-04 decision 1: D first |
| 2 | Daemon scope | (a) per user (one socket in `$XDG_RUNTIME_DIR`); (b) per project; (c) only inside Gradle (persistent worker, no CLI daemon) | (c) first: the Gradle plugin owns the lifecycle (Gradle already manages daemons and their JDK, Q225), no socket protocol to secure; the CLI stays one-shot. (a) if `gokt run` from the shell must be fast |

## Completion note
- Date: 2026-12-03
- Summary: step 1, the spike (`WarmCompileBench`, ADR-0032 "Spike"): a warm JVM compiles a stdlib-only program in 0.37 s against 4.5 s for a cold CLI, the stdlib is almost the whole frontend, 13.8 k lines of stubs add 0.3 s, 17 MB retained heap after 80 compilations. Step 2, the implementation (owner decision 2 = (c), route D): `goktBuild` and `goktStubs` run in a warm compiler process that the Gradle plugin keeps for the life of the Gradle daemon (`WarmCompilers`, `gokotlin.cli.WorkerMain`, `WorkerProtocol` shared by both as one source file). **The Gradle Worker API was tried first and rejected:** its processes are session scoped (`KeepAliveMode.SESSION`, hard-coded, internal `DAEMON` mode), so every Gradle invocation started a new one: no gain in an edit-build loop (ADR-0032 "Implementation", Q317). The plugin therefore owns the child process itself (pipe protocol, no socket), keyed by the toolchain jars (another toolchain or version is another process), at most two kept, idle exit after 15 minutes, replaced after 200 builds or when the heap stays above 60 % after a collection, and the task falls back to `javaexec` when the process cannot start or dies. Q27: requests are serialized, each carries its directory and the whole environment of the Gradle build, which the driver now uses for every tool it starts (`ToolEnv`; `GOKT_BIND`, `GOKT_BIND_DIR`, `GOKT_BIND_TRANSITIVE`, `PATH`, `GOFLAGS`, `GOPROXY`, ... of the request, never of the process), the compiler runs on a 64 MB-stack thread. Switch-off: `-Pgokotlin.worker=false` or `gokotlin { worker = false }`; tuning `-Pgokotlin.worker.maxHeap|restartAfter|idleMinutes`. `goktRun` and `goktDebug` keep `javaexec` (Q318).
- Numbers (`scripts/bench-gradle-worker.sh`, hello world from `gokt init --local-rt`, one Gradle daemon, a `.kt` edit before each run, median of 5, whole `./gradlew goktBuild` wall time): **5.88 s** with a JVM per task, **1.63 s** with the warm process. In process (spike): 0.37 s for the build itself, the rest is Gradle's own configuration and up-to-date work.
- Deviations from ticket/spec (+ ADR link): the Worker API (`processIsolation`) is not used, see above, ADR-0032 Implementation and the amendment of the "in-process worker" alternative in ADR-0026; the toolchain JVM of Q225 is unchanged (the compiler runs on the JDK of the Gradle daemon, JDK 25); no CLI daemon, no `gokt serve`: the follow-up is written in ADR-0032 ("Follow-up for P-51"): `WorkerMain` and `WorkerProtocol` are already the request loop of a per-user daemon, which would add a unix socket, authentication and the same key / idle / replacement rules; the cold CLI from a shell stays 4.5 s until then.
- Findings / open questions added to docs/open-questions.md: Q317 (Worker API sessions), Q318 (run/debug stay cold), Q319 (two Gradle daemons, two warm JVMs); Q23 and Q27 dispositioned.
- Tests: `WorkerMainTest` (cli: one process started with `GOKT_BIND_TRANSITIVE=0` builds two projects with different `gokt.yaml`, the request environment decides, exit codes 1 and 2, the no-op skip, the process stays alive), TestKit: `goktBuild and goktStubs run in one warm compiler process that later builds reuse` (same pid in the next Gradle build, request counter goes on, `-Pgokotlin.worker=false` gives no worker line, worker and one-shot `gen/` identical), `two projects with different settings in one build ...` (`--parallel`, one process, each its own `gen/`, nothing of one in the other, a build with `GOKT_BIND_TRANSITIVE=0` fails in the same process and the next one without it passes), `another toolchain class path is another warm process, the memory rule starts a fresh one` (another path, another jar, `restartAfter`). The existing tests run through the warm process too (goktBuild is the default path).
- Verification (2026-12-03, shared with P-03): `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` BUILD SUCCESSFUL (3m 22s); `./gradlew :cli:installDist && ./gradlew -p gradle-plugin check` BUILD SUCCESSFUL (all TestKit tests, 3m 4s, through the warm process); `./gradlew releaseDryRun` BUILD SUCCESSFUL (45 s, scaffold with `gokt.yaml`, `goktRun` from published artifacts).
