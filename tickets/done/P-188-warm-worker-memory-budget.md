# P-188 · Machine-wide memory budget for warm compiler workers (goktSync / goktBuild)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (found 2026-12-10, owner report) |
| Depends on | P-49 (warm workers, ADR-0032), P-101 (`goktSync`) |
| Route | major |
| Spec | docs/adr/0032-*.md (warm compiler process), `gradle-plugin/src/main/kotlin/gokotlin/gradle/WarmCompilers.kt` |

## Goal
Parallel Gradle builds of gokotlin projects (several worktrees, several IDE windows, TestKit) must not be able to exhaust the machine's memory through warm compiler workers.

## Background
On 2026-12-10 (23:14) the owner's machine (31 GB, 16 cores) hung while thrashing and needed a hard reset; on 2026-12-08/09 the kernel OOM-killer killed IntelliJ and Chrome. The owner saw `goktSync` eating the memory. At the time 4 agents ran in parallel, one per git worktree. Nothing in the design bounds memory across processes:

- `WarmCompilers` caps processes **per Gradle daemon** (`MAX_PROCESSES = 2`, `-Xmx2g` each, kept 15 min idle). Each worktree is its own build, so it gets its own daemon, and each TestKit build (`gradle-plugin` tests, which run `goktSync`/`goktBuild`) is one more daemon with its own workers.
- TestKit builds also pass `-Pkotlin.daemon.jvmargs=-Xmx3g` (`GokotlinPluginTest.runner`).
- The IntelliJ plugin runs `goktSync` after every Gradle sync (`GoktSyncRunner`), so the IDE's daemon keeps workers alive too.

- Second load at the same moment: the owner ran `goktSync` in IntelliJ for genki (`/home/caspian/development/gokotlin/genki`, a two-project build), which set off heavy re-indexing. File times show `build/gokt` (24 MB) and `app/build/gokt` (49 MB) each had 89 files rewritten at 23:12–23:13, one minute before the hang. These dirs are IDE source roots (`GoktSyncRunner`), so files rewritten with unchanged content still make IntelliJ re-index them.

So the worst case is roughly N daemons x (2 x 2 GB worker + 3 GB Kotlin daemon + daemon heap), and nothing stops it.

## Scope
- in: measure first (RSS of one warm worker after `goktSync` of the TestKit sample and of `tests/e2e` apps; record the numbers in the completion note); a **machine-wide** cap on live warm workers, shared by all Gradle daemons of the user (for example file-lock slots under `~/.gokotlin/workers/` or `java.io.tmpdir`, `FileChannel.tryLock`, released when the worker ends): when no slot is free the request waits for one with a bounded wait or runs cold in a JVM of its own. Pick one, justify it in the ADR-0032 amendment, and make sure a crashed daemon cannot leak a slot (OS lock released on process exit); a Gradle property `gokotlin.worker.maxProcesses` (machine-wide, default sized so the default stays under ~4-6 GB in total, e.g. 2); TestKit runs in `GokotlinPluginTest` use a short idle time (`-Pgokotlin.worker.idleMinutes=1`) and the smallest Kotlin daemon heap that passes; check whether the default `DEFAULT_WORKER_HEAP = 2g` and `DEFAULT_IDLE_MINUTES = 15` should come down, based on the measurements.
- in (IDE churn): `goktSync` / `goktStubs` / `goktStdlib` / `goktBuild` write a file below `build/gokt/{bindings,stdlib}` and `gen/` only when its bytes changed (compare before write; no delete + recreate of unchanged trees), so a no-op sync touches no file the IDE indexes. Find out which of the 89 files per project a second, no-change `goktSync` of genki rewrites today, and record it.
- out: Gradle daemon / Kotlin daemon sizing of the repo's own build beyond documenting it; agent orchestration rules (sentinel side, handled outside the code).

## Deliverables
- `gradle-plugin/src/main/kotlin/gokotlin/gradle/WarmCompilers.kt`: machine-wide slots
- `gradle-plugin/src/main/kotlin/gokotlin/gradle/{GokotlinPlugin,Tasks,GokotlinExtension}.kt`: `gokotlin.worker.maxProcesses`
- `gradle-plugin/src/test/...`: test that two daemons (or two `WarmCompilers` users in separate processes) never hold more workers than the cap; TestKit runner arguments
- ADR-0032 amendment; `docs/ide.md` / docs site page that lists the `gokotlin.worker.*` properties

## Acceptance criteria
- [x] Measured RSS per warm worker recorded in the completion note
- [x] With `gokotlin.worker.maxProcesses=1`, two concurrent builds in two separate project dirs never have more than one live `gokotlin.cli.WorkerMain` process (test, plus a manual `ps` check described in the note)
- [x] A daemon killed with `kill -9` does not leave a slot taken
- [x] A second `goktSync` without source changes (TestKit sample, and genki by hand) leaves the mtimes of every file below `build/gokt/bindings`, `build/gokt/stdlib` and `gen/` unchanged (test)
- [x] A build still never fails because of the worker (falls back as before)
- [ ] `./gradlew -p gradle-plugin check`, `./gradlew check` green (full gate: run by the sentinel after the batch, owner rule; targeted runs below)
- [x] Definition of Done (CLAUDE.md) satisfied, docs site updated for the new property

## Notes
- Requests to one worker are already serialized; the new limit is about the number of live processes, not concurrency inside one.
- Keep the "warm process is an optimisation that cannot fail a build" property.

## Completion note
- Date: 2026-12-11
- Measurements (JDK 25, Gradle 9.5.0, `ps -o rss`, `jcmd <pid> GC.heap_info`; copies outside the repository: `tests/plugin/sample` and `tests/e2e/bubbletea_showcase` with a `settings.gradle.kts` that includes a copy of the plugin build and `goktHome` = `cli/build/install/gokt`, `GOPROXY=off GOFLAGS=-mod=mod`, `./gradlew -p <copy> goktSync --info` after a comment edit; `free -m` showed 19-25 GB available throughout):

  | Warm process | RSS |
  |---|---|
  | TestKit sample, `-Xmx2g`, after the first `goktSync` (2 requests) / after 12 requests | 501 MB / 694 MB |
  | bubbletea showcase (39 k stub lines), `-Xmx2g`, fresh process, after 1 / 2 / 3 / 4 / 5 / 6 syncs (2 requests each) | 776 / 1004 / 1286 / 1480 / 1527 / 1688 MB |
  | the same with `MALLOC_ARENA_MAX=2` | 618 / 833 / 956 / 1142 / 1550 / 1586 MB (no difference that matters) |
  | the same with G1 periodic GC (`-XX:G1PeriodicGCInterval=20000`), then 30 / 60 / 90 s idle | 1693 MB, then 1697 / 1697 / 1697 MB (an idle process does not shrink) |
  | bubbletea, `-Xmx1g` | 0.97-1.64 GB; asked to be replaced (60 % rule) after request 13 |
  | genki copy (three projects, one daemon), `-Xmx2g`, after 15 requests | 2752 MB; heap committed 2006 MB, 1160 MB live after a full GC (`jcmd GC.run`) |
  | a start that finds no slot (`WorkerMain` exits 75) | lives 66-68 ms |

  Outside the heap a process holds 0.5-0.75 GB (metaspace 66 MB, code cache 70 MB, the rest native). Also seen: Gradle daemon (`-Xmx512m`) 1.0-1.6 GB, Kotlin daemon of the TestKit probe 1.2 GB (`-Xmx768m`), and one genki daemon with two warm processes (the published 0.5.0-alpha toolchain and this one) at about 4.5 GB, the pattern of the incident.
- Defaults from the numbers: `maxHeap` stays `2g` (genki holds 1.16 GB live, bubbletea at `1g` retires every 13 requests); `maxProcesses` 2, so about 2 x 2.75 GB = 5.5 GB at worst, 1-3.5 GB typical; `idleMinutes` 15 -> 10 (an idle process keeps its RSS and now also a slot). TestKit: Kotlin daemon `-Xmx3g` -> `-Xmx768m` (512m passed the three probe tests too, after stopping the 3g Kotlin daemon that a 768m client otherwise reuses), `-Pgokotlin.worker.idleMinutes=1`, slots in the test run's temporary directory.
- Summary (design in the ADR-0032 amendment "Amended in P-188"):
  - Machine-wide slots: `WorkerMain <idle> <slotDir> <max>` takes the first free `slot-<i>.lock` (`FileChannel.tryLock`) before its hello and holds it while it lives (`cli/.../WorkerSlots.kt`); with none free it exits with `WorkerProtocol.NO_SLOT` (75). On end of input it halts at once, so a `kill -9` of its Gradle daemon frees the slot. The worker holds the lock, not the daemon: a POSIX lock belongs to the process and closing any channel of the file drops it (checked on this JDK with a two-channel test), which a daemon with two plugin class loaders could do to itself.
  - `WarmCompilers`: key includes slot directory and limit; on `NoSlotException` it stops its own least recently used process and tries once more, else returns null with a lifecycle message `all N warm compiler slots of this machine are in use (gokotlin.worker.maxProcesses, <dir>)`; the task then runs `gokt` in a JVM of its own, now with `-Xmx` = `maxHeap`. No wait (a slot is held for a process's life, not one build). `stop()` waits for the process to end (also after `destroyForcibly`), so its slot is free when it returns; processes that ended by themselves are dropped before a new one starts.
  - Properties `gokotlin.worker.maxProcesses` (>= 1, else a `GradleException` with the reason) and `gokotlin.worker.slotDir` (default `~/.gokt/workers`), wired in `GokotlinPlugin` / `Tasks` / `GokotlinExtension` KDoc.
  - No rewrites: new shared `compiler/driver/src/shared/.../OutputFiles.kt` (`write` compares bytes; replaces a link, a directory where a file goes and a file where a directory goes; `prune` removes unlisted files and emptied directories, never follows links). Users: `StubGenerator.generate` and `GoBindings.writeExtensions` (no delete of `go/` / `gokotlin-ext/`), `Driver` (Go files, `.gokt-marks`, `Embeds.copy`; `CompileResult.outputs` lists all of them), `Gokt.build` (no delete of `gen/` before the compile, `prune(gen, outputs)` after a successful one; a failed build still removes `gen/`), `GoktStdlibTask` (own zip extraction instead of `fs.sync`). P-173 interplay: when the tests bind more than the sources, `gokt build` compiles with stubs written to `build/gokt/compile-stubs` and only the test-stub pass writes the IDE directory; before, the build pruned the test-only stubs and wrote them back right after.
- genki (a copy in `/tmp`, `--offline`; the repository was not touched):
  - published v0.5.0-alpha: a second `goktSync` with no change is all UP-TO-DATE and touches nothing; after a comment appended to `src/main/kotlin/genki/tui/Views.kt` one `goktSync` rewrote 87 + 88 + 87 stub files and 34 + 37 + 35 `gen/` files (368); `goktSync --rerun-tasks` (what a new toolchain or plugin does) rewrote 87 + 88 + 87 stubs and 3 x 62 stdlib files (448). This is the 89-files-per-project pattern of the incident (87 stubs + `gen/`).
  - with P-188 (`--include-build <plugin copy> -Pgokt.home=cli/build/install/gokt -Pgokt.bindDir=bind`): after a settling sync, a no-change `goktSync`, a comment edit + `goktSync` (6 tasks executed) and `goktSync --rerun-tasks` (12 executed) each changed 0 files below the nine IDE roots (`find -printf '%T@ %p'` before / after, diffed).
- Manual `ps` check (two measurement copies, `gradle.properties` with different `org.gradle.jvmargs` so that each has its own daemon, both `goktSync --info -Pgokotlin.worker.maxProcesses=1 -Pgokotlin.worker.slotDir=/tmp/p188-measure/slots1` started at the same moment, `ps -eo args` sampled every 0.2 s): at most 1 live `WorkerMain`; the sample got warm process 509650 (requests 1, 2), bubbletea printed the slot message twice and built cold, both BUILD SUCCESSFUL. `kill -9` of the genki daemon: both of its warm processes ended within 3 s.
- Tests:
  - `gradle-plugin` `WarmCompilersTest` (new, real processes, no Gradle): second worker with `maxProcesses=1` gets `NoSlotException` and ends, slot file names the holder, a cap of 2 gives `slot-1`, `kill -9` of a worker frees its slot; a fake daemon JVM (`FakeDaemon`) killed with `kill -9` leaves no worker and no slot; `WarmCompilers.run` returns null with the slot message when another process holds the only slot, and a second key in the same daemon takes the slot over from the first (never two live).
  - `GokotlinPluginTest` (TestKit): "with maxProcesses 1 two concurrent builds in two Gradle daemons keep one warm process, the other builds cold, and a daemon killed with kill -9 frees its slot (P-188)" (sampler every 50 ms; a refused 70 ms start is not a warm process, warm = lives 2 s or more; then `kill -9` of the warm daemon, the other daemon's next build is request 1 of a fresh warm process); "goktSync writes no file of the IDE source roots whose bytes did not change, also when its tasks run again, and removes the stale ones (P-188)" (stubs incl. a test-only `go.encoding.hex`, two packages, an `@GoEmbed` copy; second sync, `--rerun-tasks` and a comment edit change no mtime; then a removed package, import, test and embed are pruned, the unchanged stdlib and `strings.kt` keep their times, the program still runs).
  - `compiler/driver`: `OutputFilesTest` (4), `StubGeneratorTest` "P-188 generating again writes no unchanged stub ...".
- Deviations from the brief: the slot lock is held by the warm process, not by the daemon (reason above and in the ADR); slots live in `~/.gokt/workers` (gokotlin's existing per-user directory) rather than `~/.gokotlin/workers`; no bounded wait (cold at once). Extra file touched: `cli/.../Main.kt` (gen prune, compile-stubs), `compiler/driver/.../Embeds.kt`, `Driver.kt`, `GoBindings.kt`, `WorkerProtocol.kt`.
- Docs: ADR-0032 amendment + ADR index, `docs/ide.md` (warm compiler paragraph, `goktStubs` row); docs site `start/ide` (new "Warm compiler memory" section with the `gokotlin.worker.*` table), `decisions/tooling`; `pnpm run publish` ran. `docs/dialect.md`: no dialect change.
- Findings / open questions: Q531 (an OOM in the warm process still fails the build with exit code 2), Q532 (the live heap of a warm process grows per request), Q533 (pre-P-188 toolchains and plugins take no slot).
- Verification (2026-12-11, targeted per owner rule; the sentinel runs the full gate): `./gradlew :cli:installDist` PASS; `./gradlew :compiler:driver:test --tests '*OutputFilesTest*' --tests '*StubGeneratorTest*' --tests '*EmbedsTest*' --tests '*DriverTest*'` PASS (4 + 77 + 2 + 6); `./gradlew :cli:test --tests '*WorkerMainTest*' --tests '*CliTest*' --tests '*ApiDumpTest*' --tests '*ExportTest*' --tests '*DependenciesTest*'` PASS (1 + 40 + 3 + 8 + 32); `./gradlew -p gradle-plugin test --tests '*P-188*' --tests '*P-49*' --tests '*P-101*' --tests '*P-117*' --tests '*P-48*'` PASS except the concurrent test, whose first sampler counted a refused 70 ms start (fixed as above; then `--tests '*two concurrent builds*'` PASS twice); `./gradlew -p gradle-plugin test --tests '*P-173*' --tests '*P-45*' --tests '*P-82*'` PASS; probe tests with the Kotlin daemon at 768m and 512m PASS; `./gradlew goldenTest -Pcase=go_transitive` PASS.
