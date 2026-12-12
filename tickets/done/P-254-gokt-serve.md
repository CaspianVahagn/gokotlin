# P-254 · `gokt serve`: one warm compiler per user and toolchain, shared by the CLI, Gradle and the IDE

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory (owner 2026-12-12) |
| Depends on | P-249, P-250, P-252a, P-252c |
| Route | major |
| Spec | docs/research/2026-12-compiler-cost-and-bootstrap.md plan step 3; ADR-0032 ("Follow-up for P-51": `gokt serve`), P-188 (machine-wide budget); ADR-0033 |

## Goal
The machine runs at most one compiler JVM per toolchain version: a daemon started and owned by the native `gokt`, used by `gokt build/run/test`, by the Gradle tasks (which call `gokt`) and by the IDE sync; the per-Gradle-daemon warm workers go away.

## Scope
- in: `gokt` starts the daemon on demand (with the AOT cache of P-250) and talks to it over a unix socket in `~/.gokt` (permissions 0600 as authentication; Windows: named pipe or loopback with a token file, decide); version handshake; requests queued (FrontendBridge is one at a time, Q27); idle exit; a memory ceiling with replacement (rules from P-249); a crashed or busy daemon falls back to a one-shot JVM and never fails a build; `gokt serve --stop` / `--status`.
- in: the Gradle plugin's `goktBuild` / `goktStubs` / sync call `gokt` instead of `javaexec` / `WarmCompilers`; `WarmCompilers` and the slot files are removed; `goktRun` / `goktDebug` keep running the program on the terminal.
- out: native image of the compiler (postponed 2026-12-12).

## Acceptance criteria
- [x] with two Gradle daemons, a shell and the IDE sync building three projects, one compiler JVM runs (test with process count); warm hello <= 1.0 s, warm genki <= the P-249 number
- [x] memory bound documented and tested: RSS of the daemon after 50 mixed builds below the stated ceiling
- [x] daemon killed mid-build, stale socket, toolchain upgrade while running, two users on one machine: tests
- [x] `check` (full run: sentinel gate), `e2eTest`, `-p gradle-plugin check`, `launcherCheck` green; ADR-0032 amended (supersedes the per-daemon worker), docs (`start/commands`, `start/ide`) updated
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

**2026-12-12.** `gokt serve`: one compiler daemon per user and toolchain, started and used by the native `gokt` (shell, Gradle tasks, IDE sync); the per-Gradle-daemon worker of P-49 / P-188 is removed. Decisions and protocol: ADR-0032 "Amended in P-254", ADR-0033 "Amendment (P-254)"; user docs: `docs/dialect.md` ("The compiler daemon: `gokt serve`", JVM settings table), `docs/ide.md` ("Warm compiler: the compiler daemon").

- **Daemon** `gokotlin.cli.ServeMain` (cli): unix socket `~/.gokt/serve/<key>.sock` (dir 0700, socket and token 0600; `GOKT_SERVE_DIR`, `$GOKT_HOME/serve`), random token per start, `<key>.lock` held for life (a second daemon exits 75 before loading the compiler), `<key>.log`. Key = toolchain identity (names + sizes of the jars, so the same release in the Gradle cache and `~/.gokt/jars` is one daemon). Protocol 1: `compile <identity> <format> <request>` + per-request environment; `queued` / `start` / client `go` (a client that gave up is never compiled for later); frames `out` / `err` / `exit`; `retry`, `refuse`, `status`, `stop`. One compile at a time (Q27, `WorkerEntry`). Retires after a compile on `restartAfter` builds, heap >= 60 % after a collection, or RSS > heap limit + 1 GiB (`ServeMain.retireRule`); while idle on the idle limit, changed jars (size/time) and a deleted socket. Ignores SIGINT/SIGHUP. An `OutOfMemoryError` ends the connection without an exit code, so the compile reruns in a JVM of its own (Q531 resolved).
- **Client** (launcher `Serve.kt`, `CompileRequest.compileViaJvm`): connect, else start (`java -Xmx<GOKT_SERVE_HEAP> -XX:MaxMetaspaceSize=512m <AOT cache> <GOKT_JVM_OPTS> -cp <toolchain> gokotlin.cli.ServeMain ...`, poll the socket up to 20 s); never fails a build: no start, no answer in 10 s, refuse, busy > `GOKT_SERVE_WAIT` (120 s), socket path > 103 bytes or a connection lost before `exit` fall back to the one-shot `CompileMain` JVM (P-250 options). `GOKT_SERVE=off` disables it. New native command `gokt serve [--status | --stop]`.
- **Gradle plugin:** tasks run the native `gokt` with `GOKT_COMPILE_TOOLCHAIN` / `_CLASSPATH` and no compile server (`CompileServer.fromEnvironment` accepts that pair alone), pass `GOKT_JAVA_HOME` = Gradle's JDK unless set, map `gokotlin.worker=false` to `GOKT_SERVE=off` and `maxHeap` / `idleMinutes` / `restartAfter` to `GOKT_SERVE_*`. Removed: `WarmCompilers`, `WorkerMain`, `WorkerSlots`, `WorkerProtocol`, `CompilerJvm.worker`, slot files, `gokotlin.worker.maxProcesses` / `.slotDir`.
- **`gokt-jvm` keeps its own `CompileServer`** (decided, ADR-0033 amendment): it is a JVM already; the e2e runner and the cli tests (which embed it) stay unchanged.
- **Windows:** AF_UNIX + token file on every OS (decided, ADR-0032); `gokt/` vets for `GOOS=windows`; never run on Windows (Q651).
- **Request format: not bumped** (no new field); the daemon exchange is versioned on its own (`ServeMain.PROTOCOL` = 1).

**Measurements** (2026-12-12, machine shared with another agent's Gradle builds, load 5-10; native `gokt` of the checkout, installed distribution as toolchain, `gokt build --no-cache`, wall clock):

| | wall |
|---|---|
| hello, first build, daemon starts without a start-up cache | 6.6-7.1 s |
| hello, daemon starts from the AOT cache + first compile | 3.8 s |
| hello, one-shot JVM with the cache (`GOKT_SERVE=off`) | 4.1-5.0 s |
| **hello, warm** | **median 0.81 s** (0.78-1.04 s) at load 5-7; 0.83-1.16 s (median 1.03 s) at load 8-10. 0.33 s of it is the native `gokt` before the compile (Q635, Q653) |
| **genki `app`, warm** | **median 7.0 s** (6.7-9.4 s, 16 builds) |
| **genki root, warm** | **median 6.1 s** (5.8-7.3 s, 16 builds) |
| P-249's number (worker, builds 3-20) | 6.5-10.8 s, median 7.9 s |

**Memory** (`VmRSS` of the daemon, default `-Xmx2g`, ceiling = heap limit + 1 GiB = 3072 MB): 50 mixed builds (genki `app`, genki root, hello in turn) on one daemon: 1519-1755 MB, **1691 MB after build 50** (`gokt serve --status`: heap 358 MB used of 938 MB committed); a first run: 1583-1811 MB over 47 builds (83 builds of that daemon), ended by design when a rebuild of the distribution changed the jars (`retiring: the toolchain jars changed`, the next build started the new identity's daemon). The ceiling and the 60 % rule never fired. Driver: `/tmp/p254/mix.sh` (bash loop over `gokt build --no-cache`, `pgrep` + `/proc/<pid>/status`).

**Tests:** `cli` `ServeTest` (7: identity value = launcher's; three builds + `gokt serve` at once share one long-lived daemon, file modes, `restartAfter`; `kill -9` mid-compile -> build ok in a JVM of its own, stale socket replaced; jars replaced in place -> retire, another toolchain -> own daemon, `--status` / `--stop` for two; two users (two `GOKT_HOME`s; wrong token gets no answer, protocol 2 refused); `GOKT_SERVE_WAIT` fallback without a later double compile and `GOKT_SERVE=off`; the memory rule `retireRule`). "Two users" is tested as two `GOKT_HOME`s of one OS user (the directory and the token are what the code distinguishes; the 0600/0700 check against another uid is the kernel's). Plugin TestKit (`GokotlinPluginTest`): **acceptance test** `goktSync` (IDE sync) in Gradle daemon A + `goktBuild` in Gradle daemon B + a shell `gokt build`, three projects at once -> one compiler JVM, which outlives `kill -9` of Gradle daemon A and serves B again; daemon reuse and `worker=false` same `gen/`; start-up cache options; two projects one daemon with per-build environments; same toolchain elsewhere = same daemon, another toolchain another, `restartAfter`. Launcher `ServeTest` (identity, `GOKT_SERVE`, options, status line). `launcherCheck` step 4 asserts the build compiled in a daemon, step 5 that a daemon started after the cache uses it.

**Findings:** Q650 (identity by names + sizes), Q651 (Windows untested), Q652 (a hung compile has no time limit), Q653 (warm hello 0.8 s, 1.0 s only on a quiet machine; Q635 is the next saving), Q654 (`gokt-jvm` / e2e / cli tests do not use the daemon), Q655 (idle RSS, `G1PeriodicGCInterval`). Closed: Q319, Q531.

**Deviations:** "warm hello <= 1.0 s" holds at normal load (median 0.81 s) but not under load 8-10 (median 1.03 s), see Q653. Docs site (`../gokotlinDocs` start/commands, start/ide) not edited in this tree (brief: texts delivered in the major report for the sentinel to apply). `InitTest`'s Gradle scaffold build now uses a serve directory of its own (it had started a daemon in the user's `~/.gokt/serve`).

**Verification:**
- `:cli:installDist launcherSync launcherCheck`: check-launcher OK, BUILD SUCCESSFUL (first run failed on `CommandTableTest`'s native command list, which now includes `serve`; fixed)
- `:cli:test :compiler:driver:test`: BUILD SUCCESSFUL (afterwards `InitTest` changed to its own serve directory; `:cli:test --tests gokotlin.cli.InitTest` green, no `~/.gokt/serve` created)
- `-p gradle-plugin check`: 35 tests pass (34 `GokotlinPluginTest`, 1 `ProgramFileTest`); `validatePlugins` then refused `@Optional` on the three `@Internal` worker properties, removed, `validatePlugins compileTestKotlin` green
- `e2eTest`: 24 passed, 0 failed
- `go vet ./...` of `gokt/` for linux and `GOOS=windows`: clean
- full `check` / `goldenTest` not run here (sentinel gate; no compiler or emitter change)
