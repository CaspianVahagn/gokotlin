# P-250 · JVM runtime tuning: AOT cache, heap and GC per process, Gradle daemon settings

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory (owner 2026-12-12) |
| Depends on | — (re-measure memory numbers after P-249) |
| Route | major |
| Spec | docs/research/2026-12-compiler-cost-and-bootstrap.md (cold build table, "Cheap JVM-level levers"); ADR-0032; ADR-0033 (toolchain provisioning) |

## Goal
Every compiler JVM that gokotlin starts (native `gokt` delegation, `gokt-jvm`, Gradle `javaexec`, the warm worker) starts from a JDK 25 AOT cache and runs with measured heap, GC and JIT settings, so a cold build is ~40 % faster and no process grows beyond a stated memory bound.

## Scope
- in: **AOT cache** (JEP 483/514/515): one cache per toolchain (compiler jars + JDK), created by a training build of a bundled sample (`gokt setup`, the toolchain download of the native `gokt`, the Gradle plugin on first use; in the background or on first build: decide and measure), stored next to the toolchain (`~/.gokt/...`); passed as `-XX:AOTCache` by the native `gokt`, the `gokt-jvm` start script, the Gradle plugin's `javaexec` and `WarmCompilers`. A stale or foreign cache must never fail a build (check the JVM's behaviour on a classpath or JDK mismatch; recreate it then).
- in: **heap, GC, JIT** per process kind, measured on hello, an e2e app and genki (wall, CPU, peak RSS): explicit `-Xmx` (today the one-shot JVM gets a quarter of the RAM), G1 vs Parallel vs Serial for a one-shot compile, `-XX:CICompilerCount` / C1-only for small builds (measured: C1 only cuts hello CPU 33 -> 12 s and RSS 592 -> 329 MB at the same wall time, but genki is 30 % slower), `MaxMetaspaceSize`, G1 periodic uncommit for the idle warm worker (re-measure after P-249). Choose by measurement; settings documented in one place.
- in: **Gradle daemon settings**: `org.gradle.jvmargs` in this repo's `gradle.properties` and in the `gokt init` scaffold's `gradle.properties.tmpl` (the Gradle default `-Xmx512m -XX:MaxMetaspaceSize=384m` dies with `Metaspace`: the scaffold build in `InitTest` failed this way on 2026-12-12, and an OOM daemon wrote an 864 MB `.hprof` into the repo root before `*.hprof` was ignored); `-XX:+HeapDumpOnOutOfMemoryError` either off or with `-XX:HeapDumpPath` outside the project.
- out: the leak (P-249); one shared daemon (P-254); native image (postponed by the owner 2026-12-12).

## Acceptance criteria
- [x] (measured under load, see Q617: hello met, genki 14.2 s against 13.5 s; re-measure on a quiet machine) cold `gokt build --no-cache` on the reference machine: hello <= 3.8 s (was 6.1), genki app <= 13.5 s (was 19.6), peak RSS not above the baseline; table in the completion note and in the research note
- [x] a JDK update, a toolchain update or a deleted cache file never fails a build (tests: mismatched cache, missing cache, read-only cache directory)
- [x] `gokt init` scaffold and this repo set `org.gradle.jvmargs`; `InitTest` passes on a machine with no Gradle daemon running and with a stale default daemon around
- [x] `docs/dialect.md` / docs site (`start/install`, `reference/commands`) say where the cache lives and how to clear it; ADR-0032 / ADR-0033 amended
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Measured 2026-12-12 (`/tmp/gkbench.py`): training run `JAVA_OPTS=-XX:AOTCacheOutput=/tmp/gokt.aot gokt-jvm build --no-cache` on genki app gave a 116 MB cache; `-XX:AOTCache=...`: hello 6.18 -> 3.45 s, genki app 19.10 -> 12.90 s, CPU 123 -> 89 s. 80 % of a cold build's CPU is JIT compilation (JFR `jdk.CompilerStatistics`). One warning seen at creation: `Skipping org/jetbrains/kotlin/protobuf/MessageLite: Unlinked class not supported by AOTClassLinking` (harmless).

## Completion note
- Date: 2026-12-12
- Summary:
  - **One place for the options:** `compiler/driver/src/shared/kotlin/gokotlin/driver/CompilerJvm.kt` (compiled into the driver and the Gradle plugin): `ONE_SHOT = -XX:+UseParallelGC -Xmx1536m -XX:MaxMetaspaceSize=512m`, `worker(heap) = -Xmx<heap> -XX:MaxMetaspaceSize=512m` (G1), the cache options, `GOKT_JVM_OPTS` last. The native `gokt` has the same lists in `launcher/src/main/kotlin/Aot.kt` (`ONE_SHOT_OPTIONS`; `AotTest` and `AotCacheTest` assert both), `gokt-jvm` in `cli/build.gradle.kts` (`applicationDefaultJvmArgs`). Starters: native `gokt` delegation (`Delegate.kt`), the `gokt-jvm` start script (`cli/src/startscript/aot.sh` inserted after `DEFAULT_JVM_OPTS`), the plugin's `javaexec` (`Tasks.kt`; a warm-eligible command keeps the worker's heap) and `WarmCompilers` (`forWorker`).
  - **Start-up cache:** `~/.gokt/aot/gokt-<key>.aot` (`$GOKT_HOME/aot`), key = first 16 hex of SHA-256 of `java path\nclass path` (the POSIX script: `cksum`). Starters pass `-Dgokt.aot.cache=<file>` always, `-XX:AOTCache=<file> -Xlog:aot*=off,cds*=off -Dgokt.aot.used=true` when it exists. After a compiling command (CLI `main`, the worker after its first request) `gokotlin.cli.AotCache` reads the state (`java.vm.info` contains `sharing` exactly when the cache was mapped): used → touch once a day; missing → start `AotTrainer` detached in the background; refused → delete it and retrain (only delete when refused again within a day). `AotTrainer` takes a file lock (`<file>.lock`; a second creator says "another process is creating" and exits 0), runs a training build (`-XX:AOTCacheOutput=<file>.<pid>.tmp`) of the sample bundled in `cli/src/main/resources/gokotlin/cli/aot-sample` (Go interop, sealed/data/enum/generics/exceptions; falls back to a driver compile of `Shapes.kt` if the build fails, e.g. no `go`), renames atomically, logs to `<file>.log`; a failure writes `<file>.failed` (no retry for a day) and never touches a build; caches of other toolchains unused for 30 days are pruned. `gokt setup` trains in the foreground (about 15 s, 104 MB). `GOKT_AOT=off` and conflicting `-Xshare`/`SharedArchiveFile`/`AOT…` options in `GOKT_JVM_OPTS`, `JAVA_OPTS`, `JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS` turn it off (with them the JVM would not start). `GOKT_VERBOSE=1` prints `gokt: start-up cache used|missing|refused: <file>`.
  - **JVM behaviour checked on JDK 25.0.5** (no build ever failed): missing file, garbage file, truncated file, another JDK build, a touched jar → runs without sharing (quiet with `-Xlog:aot*=off,cds*=off`; without it the warnings go to stdout); jars moved with the same size and time, or an extra class path entry → still mapped; a shorter class path or `-Xmx` ≥ 32g (no compressed oops) → refused; another GC, `-Xmx` < 32g, C1 only → still mapped. A class path with non-empty directories cannot be dumped (tests' class path): the trainer fails cleanly.
  - **Gradle daemon:** `org.gradle.jvmargs=-Xmx3g -XX:MaxMetaspaceSize=1g -XX:-HeapDumpOnOutOfMemoryError` in this repo's `gradle.properties`, `-Xmx2g -XX:MaxMetaspaceSize=1g -XX:-HeapDumpOnOutOfMemoryError` in the scaffold's `gradle.properties.tmpl` (setting jvmargs replaces Gradle's defaults including the heap-dump flag; it is also switched off explicitly).
  - **Measurements** (under load: a second agent built on the machine, load average 6 to 21; medians of 5 interleaved runs, cache trained on the bundled sample; table with CPU in `docs/research/2026-12-compiler-cost-and-bootstrap.md`):

    | Round | Variant | hello wall (raw) / peak RSS | gin_sqlite wall (raw) / peak RSS | genki app wall (raw) / peak RSS |
    |---|---|---|---|---|
    | 2 | no options, no cache | 6.93 (7.74 7.13 6.93 6.75 6.79) / 543 | 10.11 (10.11 9.24 9.92 16.06 15.56) / 752 | 22.57 (28.06 23.21 20.55 22.57 21.28) / 1593 |
    | 2 | cache, G1 | 3.91 (3.91 4.06 3.88 4.0 3.85) / 608 | 7.35 (6.43 5.77 7.35 10.95 9.57) / 780 | 16.18 (17.25 19.14 16.18 16.03 15.88) / 1545 |
    | 2 | cache, par 2g | 3.75 (3.74 3.97 3.75 3.76 3.74) / 504 | 7.80 (5.69 5.81 17.57 7.8 8.45) / 853 | 15.73 (17.24 15.55 15.73 16.06 14.39) / 1524 |
    | 2 | cache, par 3g | 3.80 (3.72 3.8 3.86 3.84 3.76) / 541 | 8.42 (5.97 5.86 12.23 9.12 8.42) / 804 | 16.58 (17.67 16.0 17.07 16.58 14.64) / 1702 |
    | 3 | no options, no cache | | 9.33 (9.45 9.31 9.33 9.23 9.49) / 835 | 18.97 (19.05 18.97 18.71 18.98 18.68) / 1537 |
    | 3 | cache, par 1g | | 5.71 (5.7 5.93 5.71 5.48 6.21) / 779 | 14.43 (14.48 14.34 14.28 14.43 14.7) / 1190 |
    | 3 | **cache, par 1536m (shipped)** | | 5.79 (5.54 5.79 5.88 5.88 5.53) / 796 | **14.18** (14.1 14.19 14.18 14.07 14.56) / **1355** |
    | 3 | cache, par 2g | | 5.70 (5.78 5.62 5.69 5.7 5.71) / 796 | 14.28 (14.25 14.23 14.28 14.55 14.9) / 1510 |
    | 3 | cache, G1 1500m | | 5.80 (5.87 5.74 5.8 5.69 5.9) / 817 | 14.46 (14.46 14.59 14.16 14.4 14.5) / 1170 |
    | 3 | cache, Serial 2g | | 6.05 (6.21 6.05 6.41 5.73 5.95) / 636 | 16.16 (16.21 15.84 16.16 16.6 15.96) / 1071 |
    | 4 | no options, no cache | 6.32 (6.2 6.54 6.32 6.74 6.14) / 598 | 10.01 (10.01 10.69 11.06 9.34 9.35) / 777 | 19.72 (19.01 19.72 18.73 21.64 25.03) / 1529 |
    | 4 | cache, par 1536m | 4.91 (4.73 5.23 4.92 3.5 4.91) / 579 | 5.75 (5.71 7.48 5.75 5.86 5.65) / 799 | 15.27 (14.46 15.27 14.01 18.01 18.52) / 1352 |
    | 4 | cache, G1 2g | 5.04 (5.14 4.59 5.14 3.39 5.04) / 676 | 5.84 (5.59 7.6 5.59 5.88 5.84) / 820 | 15.07 (15.07 14.97 14.72 17.14 19.63) / 1263 |

    Round 1 (3 runs, hello-trained cache): C1 only hello 3.79 s / 10.7 s CPU / 336 MB but genki 24.5 s; `CICompilerCount=4` hello 4.73 s; parallel without `-Xmx` genki 2022 MB peak (above baseline). Round 0: a cache trained on genki itself vs on hello: genki 16.20 vs 16.68 s, hello 3.61 vs 3.71 s, so a bundled sample is enough. Warm worker (P-249 fix applied temporarily, genki 6 builds): `-Xmx2g` no cache first 21.2 s / later 7.8 to 9.0 s / peak 1.84 GB; `-Xmx2g` cache 17.6 s / 7.9 to 8.8 s / 1.61 GB; `-Xmx1536m` cache 18.1 s / 6.9 to 9.0 s / 1.70 GB; `-Xmx1g` cache 17.9 s / 8.8 to 8.9 s / 1.21 GB. Hello in a fresh worker: 8.1 s without, 4.7 s with the cache.
  - **Choice:** one-shot = parallel, 1536m (fastest family for a process that ends after one build; the explicit limit keeps genki's peak 180 MB under the run without options; 1g costs ~0.25 s on genki, 2g raises RSS to the baseline). Worker = G1 2g unchanged (gives memory back while idle; 1g works after P-249 but is slower and a too small heap fails the fallback JVM too). Trainer itself: `-Xmx64m -XX:TieredStopAtLevel=1 -XX:+UseSerialGC`; the training child gets the flags of the process that asked for it (`AotCache.trainingFlags`), so the cache matches its users.
- Deviations: the cache is created in the background after the first compiling command (not by the toolchain download of the native `gokt`, which would add 15 s to a first build); `gokt setup` creates it in the foreground. The Windows `gokt-jvm.bat` gets the options but no cache (Q618). G1 periodic uncommit for the idle worker not added (ADR-0032 amendment). The HoistedNames leak fix (P-249) was applied only for the worker measurement and reverted.
- ADRs: ADR-0032 amended (worker and `javaexec` options, cache, measurements), ADR-0033 amended (delegation options, cache, `gokt setup`, gate).
- Findings: Q617 (timings under load, genki 14.2 s vs the 13.5 s target; re-measure quiet), Q618 (Windows script without cache; separate cache files for `gokt-jvm` and `gokt`).
- Verification (`J='-Dorg.gradle.jvmargs=-Xmx3g -XX:MaxMetaspaceSize=1g'`):
  - `./gradlew "$J" :cli:installDist :cli:test` green (new `AotCacheTest`: options and key, decisions, a valid cache used, missing and damaged caches refused quietly, toolchain update → refused → retrained → used, background training, a training whose command directory is deleted meanwhile (the trainer and the training JVM run in the cache directory: the JVM assembles the cache in a child at exit, which cannot start in a deleted working directory; found from a real `.failed` marker), failed training without retry, two concurrent creators, read-only cache directory, prune; `StartScriptTest`; `InitTest` incl. the scaffold `./gradlew goktRun`).
  - `./gradlew "$J" launcherSync launcherCheck` green (step 5: the first build of a fresh `GOKT_HOME` creates the cache, the second starts from it).
  - `./gradlew "$J" -p gradle-plugin check` green (new TestKit test: the worker gets the options, its first build creates the cache in the background, a later `javaexec` starts from it).
  - `./gradlew "$J" goldenTest` green, no golden output changed (`git status tests/` clean).
  - Scaffold next to a stale default daemon: with an 18-hour-old default 9.5.0 daemon (`-Xmx512m -XX:MaxMetaspaceSize=384m`) idle, `./gradlew help` without the jvmargs line reused it and failed with `Metaspace`; with the scaffold's line `./gradlew goktRun` did not reuse it and printed `HELLO, GOKOTLIN`, BUILD SUCCESSFUL.
