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
- [ ] cold `gokt build --no-cache` on the reference machine: hello <= 3.8 s (was 6.1), genki app <= 13.5 s (was 19.6), peak RSS not above the baseline; table in the completion note and in the research note
- [ ] a JDK update, a toolchain update or a deleted cache file never fails a build (tests: mismatched cache, missing cache, read-only cache directory)
- [ ] `gokt init` scaffold and this repo set `org.gradle.jvmargs`; `InitTest` passes on a machine with no Gradle daemon running and with a stale default daemon around
- [ ] `docs/dialect.md` / docs site (`start/install`, `reference/commands`) say where the cache lives and how to clear it; ADR-0032 / ADR-0033 amended
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Measured 2026-12-12 (`/tmp/gkbench.py`): training run `JAVA_OPTS=-XX:AOTCacheOutput=/tmp/gokt.aot gokt-jvm build --no-cache` on genki app gave a 116 MB cache; `-XX:AOTCache=...`: hello 6.18 -> 3.45 s, genki app 19.10 -> 12.90 s, CPU 123 -> 89 s. 80 % of a cold build's CPU is JIT compilation (JFR `jdk.CompilerStatistics`). One warning seen at creation: `Skipping org/jetbrains/kotlin/protobuf/MessageLite: Unlinked class not supported by AOTClassLinking` (harmless).
