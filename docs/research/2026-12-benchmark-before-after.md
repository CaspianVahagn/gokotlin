# Compile time and memory before and after the optimisation batch (genki)

Date: 2026-12-12. Owner request: before/after metrics in seconds and heap size for the batch P-249..P-254 (plus P-256, P-259, P-260), on the genki project, fine-grained and total.

| | |
|---|---|
| **Before** | toolchain of `1e1f1b6` (P-246, before P-249), frozen in `~/.cache/gokt-bench/before`; `gokt-jvm build`, the warm worker of P-49 / P-188 (`WorkerMain`) |
| **After** | master `2224ccb` (P-254); native `gokt` (built from `gokt/`) with the installed distribution as toolchain; one-shot JVM (`GOKT_SERVE=off`) or the compiler daemon of `gokt serve` |
| **Project** | a frozen copy of genki: root (14 k lines of Kotlin with its Go stubs) and `app` (the root plus a `path:` dependency) |
| **Machine** | 16 threads, 31 GB; both runs back to back, no other builds running (load 3.8 before the start, up to 6 from the runs themselves) |
| **Scripts** | `~/.cache/gokt-bench/compare.sh` (before), `compare-after.sh` (after), `gkbench.py` (wall, CPU, peak RSS of the process tree), `jfrstage.py` / `jfrjvm.py` (JFR); raw output `report-raw.log` |

Every cold row is the median of 5 runs of `build --no-cache` with warm Go and binding caches. CPU is user + system of the whole process tree; RSS is the largest resident size of one process in the tree.

## Totals

| Scenario | Before: wall | Before: CPU | Before: peak RSS | After: wall | After: CPU | After: peak RSS | Wall change |
|---|---:|---:|---:|---:|---:|---:|---:|
| cold build genki root, one JVM per build, **no start-up cache** | 17.88 s | 114.3 s | 1465 MB | 16.65 s | 104.4 s | 1247 MB | -7 % |
| cold build genki app, one JVM per build, **no start-up cache** | 19.24 s | 123.2 s | 1518 MB | 18.28 s | 114.7 s | 1290 MB | -5 % |
| cold build genki root, one JVM per build, **with the start-up cache (P-250)** | 17.88 s | 114.3 s | 1465 MB | **12.56 s** | 84.6 s | 1246 MB | **-30 %** |
| cold build genki app, one JVM per build, **with the start-up cache (P-250)** | 19.24 s | 123.2 s | 1518 MB | **14.18 s** | 93.2 s | 1265 MB | **-26 %** |
| no-op build genki app (nothing changed) | 0.25 s | 0.85 s | 108 MB | **0.02 s** | 0.02 s | 23 MB | **-92 %**, no JVM (P-251) |
| warm build genki app (median, steady state) | 7.65 s ¹ | | | **6.81 s** ² | | | -11 % |
| warm build genki root (median) | 7.19 s ¹ | | | **5.93 s** ² | | | -18 % |

¹ Compile time only: the benchmark client talks to `WorkerMain` directly, without the CLI or Gradle in front.
² The whole `gokt build --no-cache` command, including the native resolution and binding (about 1.1 s, below); the compile in the daemon alone is about 1.1 s less.

## Memory of the warm compiler (the reason for P-249 and P-254)

| | Before: per-Gradle-daemon worker (`-Xmx4g` for this run) | After: `gokt serve` daemon (default `-Xmx2g`) |
|---|---|---|
| heap after the builds | grew by about 235 MB per build: 299 MB after build 1, 2456 MB after build 10, **4096 MB after build 17** | 512 MB used of 950 MB committed after 21 builds (`gokt serve --status`) |
| resident size | 4903 MB after 10 app builds | 1505 MB after the first build, **1665 to 1723 MB** from build 3 to 21, not growing |
| outcome | **build 17 ran out of memory** (46 s, exit 2, the worker died) | 21 of 21 builds ok; retires by itself above heap limit + 1 GiB (3072 MB) |
| processes | one worker per Gradle daemon (P-188 capped them at 2 per user) | one daemon per user and toolchain for the shell, every Gradle daemon and the IDE sync |

## Fine-grained: where a cold build spends its time

Main-thread samples of one JFR-recorded cold build each (`settings=profile`, one sample per 10 ms, so 100 samples ≈ 1 s). Before: `gokt-jvm` without a start-up cache. After: one-shot JVM with the start-up cache. The native `gokt`'s own work is not in the JVM profile; it has its own row.

| Stage | Before root | After root | Before app | After app |
|---|---:|---:|---:|---:|
| frontend: FIR resolve | 4.13 s | 4.10 s | 4.61 s | 4.75 s |
| frontend: checkers | 2.46 s | 2.37 s | 2.51 s | 2.60 s |
| frontend: fir2ir | 1.57 s | 1.65 s | 1.60 s | 1.79 s |
| frontend: raw FIR from the light tree | 0.89 s | 1.03 s | 0.87 s | 1.03 s |
| frontend: setup, parse, other | 0.12 s | 0.21 s | 0.19 s | 0.23 s |
| **binding** (`go list`, `gokt-bind`, stubs) **in the JVM** | **2.01 s** | **0 s** | **1.95 s** | **0 s** |
| gokotlin lowerings (`Phases`) | 0.66 s | 0.75 s | 0.82 s | 0.82 s |
| IR to Go AST (`IrToGo`) | 0.84 s | 0.96 s | 1.44 s | 1.26 s |
| Go printer and `gofmt` | 0.15 s | 0.14 s | 0.14 s | 0.13 s |
| other (CLI, digest, files, layout) | 0.33 s | 0.12 s | 0.43 s | 0.19 s |
| **main thread total** | **13.16 s** | **11.33 s** | **14.56 s** | **12.80 s** |
| native `gokt`: resolution and binding with warm caches (`gokt bind`, outside the JVM) | | | n/a | 1.09 s wall, 1.9 s CPU, 49 MB |

JVM-wide, from the same recordings:

| | Before root | After root | Before app | After app |
|---|---:|---:|---:|---:|
| JIT compilations | 27 270 | 25 384 | 28 447 | 26 451 |
| JIT time (all compiler threads) | 88.2 s | 86.6 s | 96.8 s | 96.1 s |
| GC collections / pause sum | 33 / 0.36 s | 17 / 0.65 s | 36 / 0.42 s | 21 / 0.77 s |
| heap used, peak | 726 MB | 638 MB | 745 MB | 667 MB |
| heap committed, peak | 1020 MB | 772 MB | 864 MB | 764 MB |
| metaspace used, peak | 70 MB | 78 MB | 71 MB | 69 MB |
| classes loaded | 10 657 | 10 286 | 10 699 | 10 340 |

## Reading

- **Biggest wins**:
  - **The warm compiler no longer leaks.** The old worker died after 17 genki builds; the daemon stays at about 1.7 GB.
  - **A build with nothing to do starts no JVM**: 20 ms instead of 250 ms.
  - **Cold builds are 26 to 30 % faster** with the start-up cache, which `gokt setup` or the first build creates.
  - **Binding left the JVM**: about 2 s of main-thread time per genki build. In the native `gokt` it takes about 1.1 s, almost all of it `go list` (Q635).
- **The cold peak resident size fell by 220 to 230 MB.** Causes: the parallel collector with a 1.5 GB heap limit instead of a quarter of the RAM (P-250), and no binder objects in the JVM.
- **Unchanged**:
  - **The Kotlin frontend is still about 75 % of the compile.** FIR resolve, checkers and fir2ir take 8 to 9 s of genki.
  - **JIT compilation of the compiler still costs about 90 CPU-seconds per cold build.** The start-up cache shortens the wall time but does not remove the JIT.

  Both are out of reach of this batch. The two ways to go further are pruning the stubs (P-255, on hold: the IDE needs the full set) and a native image of the compiler (postponed 2026-12-12).
- **The P-250 target for a cold genki app build was 13.5 s.** Measured quietly it is 14.18 s for `app` and 12.56 s for the root (Q617).
