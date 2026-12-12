# P-249 · Warm compiler worker: no heap growth across builds (Q612)

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory (owner 2026-12-12) |
| Depends on | — |
| Route | major |
| Spec | docs/research/2026-12-compiler-cost-and-bootstrap.md (warm build table, Q612); ADR-0032 (warm compiler, P-188 memory budget); Q27 |

## Goal
A warm compiler process (`WorkerMain`) builds a genki-sized project any number of times with a flat live heap, so it never dies of `OutOfMemoryError` and never has to be replaced for memory.

## Scope
- in: find what retains ~235 MB per genki build (heap dumps after build 1, 3 and 5 of `/tmp/genki-bench`-like project in one worker: `jcmd <pid> GC.heap_dump`, dominator tree / retained size by class; suspects: the IntelliJ application environment and its caches created once (Q27), FIR session / symbol provider caches, `Disposer` roots of per-request environments that are never disposed, static caches in `frontend-bridge` / `backend` / `stubgen` keyed by path); fix it so each request releases its project environment, sessions and IR; a regression test.
- in: the worker's memory rules after the fix (60 % retire rule, 200-build replacement, `-Xmx2g`) re-checked with the measured live set; keep, lower or drop them with numbers.
- out: JVM flags and the AOT cache (P-250); the shared daemon (P-254).

## Acceptance criteria
- [ ] the retaining path(s) named in the completion note (class, field, why it lives across requests)
- [ ] 20 builds of genki's `app` and root alternately in one worker with `-Xmx2g`: no failure, heap in use after a full GC at build 20 within 10 % of build 3 (numbers in the completion note)
- [ ] a driver or cli test that compiles a medium project (e.g. the `bubbletea_showcase` e2e sources or a golden set) N times in one process and fails when the retained heap after a full GC grows by more than a bound per build
- [ ] outputs unchanged: `goldenTest`, `e2eTest`, `WorkerMainTest` and the plugin TestKit tests green
- [ ] ADR-0032 amended (memory section); Q612 closed
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Measured 2026-12-12: heap after build grows 1.7 -> 2.5 GB over 10 genki-app builds, then 2.7 -> 3.9 GB over 6 root builds (`-Xmx4g`); `-Xmx2g` dies in the light-tree parser during the second app build. Driver for the measurement: `/tmp/warmclient.py` (speaks `WorkerProtocol`; needs `GOKT_BIND_DIR`). ADR-0032 recorded 1.16 GB live for genki on 2026-12-11, so part of the growth may be new (P-245 double generation keeps two Go ASTs? check).
