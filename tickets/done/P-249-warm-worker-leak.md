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
- [x] the retaining path(s) named in the completion note (class, field, why it lives across requests)
- [x] 20 builds of genki's `app` and root alternately in one worker with `-Xmx2g`: no failure, heap in use after a full GC at build 20 within 10 % of build 3 (numbers in the completion note)
- [x] a driver or cli test that compiles a medium project (e.g. the `bubbletea_showcase` e2e sources or a golden set) N times in one process and fails when the retained heap after a full GC grows by more than a bound per build
- [ ] outputs unchanged: `goldenTest`, `e2eTest`, `WorkerMainTest` and the plugin TestKit tests green (`goldenTest` and `WorkerMainTest` green here; `e2eTest` and TestKit left to the sentinel's full gate)
- [x] ADR-0032 amended (memory section); Q612 closed
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Measured 2026-12-12: heap after build grows 1.7 -> 2.5 GB over 10 genki-app builds, then 2.7 -> 3.9 GB over 6 root builds (`-Xmx4g`); `-Xmx2g` dies in the light-tree parser during the second app build. Driver for the measurement: `/tmp/warmclient.py` (speaks `WorkerProtocol`; needs `GOKT_BIND_DIR`). ADR-0032 recorded 1.16 GB live for genki on 2026-12-11, so part of the growth may be new (P-245 double generation keeps two Go ASTs? check).

## Completion note
- Date: 2026-12-12
- **Retaining path** (JFR `OldObjectSample`, `path-to-gc-roots=true`, dumped after build 3 of a worker; all 121 sampled old objects of the builds had this chain; the class histogram between builds 1 and 5 showed the whole FIR, IR and light tree growing: `PsiBuilderImpl$StartMarker` +153 MB, `KtLightSourceElement` +53 MB, `IElementType[]` +1018 arrays, the IR classes): `gokotlin.backend.lower.HoistedNames.original` (a static `synchronizedMap(IdentityHashMap<IrVariable, Name>)`, P-138) -> `IrVariableImpl` -> `_parent` `IrFunctionImpl` -> `IrFileImpl` -> `module` `IrModuleFragmentImpl` -> `files` -> every `IrFileImpl` -> `metadata` `FirMetadataSource$File` -> `FirFileImpl` -> `source` `KtLightSourceElement` -> `PsiBuilderImpl` (`myLexTypes`, `myLexStarts`, the markers). It lived across requests because the map is a field of an `object` (the class is held by the app class loader) and removed a local only when `restoreUnless` gave it its old name back; a local that keeps the `val`'s name (aliasable: not a boxed `MutableList`) stayed in it for the life of the process, and with it the whole build (stdlib and binding stubs included). The IntelliJ application / project environment of `Pipeline.environmentReady`, the FIR sessions, `StdlibSources`, `SourceFactsCache`, `GoBindings` and the other backend registries (`FusedLocals`, `NestedClasses`: already weak; `TypeMapper`'s thread-locals: scoped and restored) were not on any path: after the fix 14 MB stay after a full collection, from build 1 on.
- **Fix**: `HoistedNames.original` is a `synchronizedMap(WeakHashMap<IrVariable, Name>)`, like `FusedLocals` and `NestedClasses`. `IrVariable` overrides neither `equals` nor `hashCode` (checked with `javap` on 2.4.21: `IrElementBase`, `IrDeclarationBase`, `IrVariable`, `IrVariableImpl`), so lookups are by identity as before; an entry lives while its local is reachable, which every local that `restoreUnless` visits is (it walks the IR of the user's files). Output is unchanged by construction (goldens below). No Kotlin compiler internals touched; ADR-0001 unchanged.
- **Measurements** (genki copy `/tmp/genki-p249`, its `rt` replace pointed at this tree; a client of `WorkerProtocol` that sends `gokt build --no-cache` to one `WorkerMain` for `app` and the root alternately and runs `jcmd <pid> GC.run` + `GC.heap_info` after each build; the machine was shared with another agent's builds, load 6-10, so wall times vary by about 2 s):

  | Build | 1 (app) | 2 (root) | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | 15 | 20 |
  |---|---|---|---|---|---|---|---|---|---|---|---|---|
  | before, `-Xmx2g`: live after full GC | 262 MB | 500 | 747 | 986 | 1233 | 1472 | 1719 | 1959 | OOM, worker gone | | | |
  | before: wall | 25.8 s | 12.0 | 9.8 | 8.0 | 9.0 | 7.4 | 9.3 | 20.3 | | | | |
  | after, `-Xmx2g`: live after full GC | 14 MB | 14 | 14 | 14 | 14 | 14 | 14 | 14 | 14 | 14 | 14 | 14 |
  | after: wall | 29.7 s | 14.7 | 10.8 | 7.9 | 7.7 | 6.5 | 7.5 | 6.7 | 9.5 | 8.7 | 8.2 | 8.1 |

  Build 20 against build 3: 14 MB = 14 MB (criterion: within 10 %). After the fix the heap in use right after a build (before a collection) is 0.35-0.74 GB. `-Xmx1g` and `-Xmx512m` (6 builds each, fixed): all exit 0, 14 MB live; from build 3 on 8.4-11.4 s (`1g`) and 8.4-10.5 s (`512m`).
- **Memory rules** (ADR-0032 "Amended in P-249"): `-Xmx2g` kept (a genki build fits in 512 MB, so `1g` would do; heap, GC and JIT settings of every compiler JVM are P-250's, which depends on this ticket and re-measures); the 60 % rule kept as a safety net (it no longer fires for genki: at most 0.74 of 1.2 GB before a collection); replacement after 200 builds kept (one cold start of about 25 s per 200 builds; 20 builds showed no growth at all).
- **Test**: `compiler/driver/src/test/kotlin/gokotlin/driver/WarmHeapTest.kt`: eight golden cases (`collection_chain`, `collection_fusion`, `nested_class`, `exceptions_basic`, `lambdas`, `generics`, and two failing compiles, `sealed_missing` (frontend error) and `collections_unsupported` (gokotlin diagnostics after the lowerings)) through `Driver.compile`, eight rounds in one JVM; after each round `System.gc()` until two readings agree within 1 MB; fails when the heap grows by more than 2 MB per round from round 3 to round 8. Without the fix it fails (33 -> 149 MB, 16.6 MB per round); with it 17 MB in every round. About 42 s on a loaded machine. Owner 2026-12-12: a separate task, `./gradlew :compiler:driver:leakTest` (excluded from `:compiler:driver:test`, run by `releaseDryRun`).
- **The P-245 question of the Notes** (two Go ASTs kept?): nothing of a build is kept at all (14 MB live).
- Deviations: none in code. `e2eTest` and the plugin TestKit tests were not run here (targeted tests only; the sentinel's full gate runs them); the change cannot alter output (identity lookups as before, golden outputs unchanged).
- Docs: ADR-0032 amendment "Amended in P-249" + ADR index; Q612 and Q532 (P-188's "live heap grows per request", the same leak) moved to `docs/close_questions.md` as resolved; research note `docs/research/2026-12-compiler-cost-and-bootstrap.md` says the leak is fixed. No user-visible behaviour or setting changed (the defaults stay), so no `docs/dialect.md` or docs-site change. Q531 (an OOM fails the build with exit code 2) stays open: still true, only much less likely.
- Verification (2026-12-12, targeted):
  - `./gradlew :cli:installDist :compiler:frontend-bridge:test :compiler:driver:test :cli:test --tests '*Worker*'` PASS (frontend-bridge 51, driver 275 with 1 skipped, `WorkerMainTest` 1)
  - `./gradlew :compiler:driver:test --tests '*WarmHeapTest*'` FAIL without the fix (16.6 MB per round), PASS with it
  - `./gradlew goldenTest` PASS (478 passed, 0 failed; no `.go` rewritten)
  - worker series above: 20 builds at `-Xmx2g`, all rc=0, flat at 14 MB
