# P-436 · IntelliJ plugin: goktSync and a stub refresh when go.mod, gokt.yaml or an `import go.` line changes

| Field | Value |
|---|---|
| Stage / WP | S8 tooling (owner request 2026-12-21, for 0.16.0-alpha) |
| Depends on | P-435 (for go.mod; the import part stands alone) |
| Route | scout |
| Spec | docs/ide.md "goktSync after a sync (P-101, Q223)" |

## Goal
Completion for a new dependency or a new `import go.…` appears within seconds, with no Gradle sync, no manual task and no "Invalidate Caches / Restart".

## Problem (owner)
The plugin runs `goktSync` only after a Gradle sync (`GoktSyncRunner`). Editing `go.mod`, `go get`, `gokt add dep` or adding an `import go.…` line triggers no sync, so the stubs stay stale. When the stubs are written outside the IDE, the index sometimes does not pick up the new files for a long time. The owner's workaround is Invalidate Caches and restart.

## Scope
- in:
  - **Watch.** An `AsyncFileListener` or `BulkFileListener` watches `go.mod` and `gokt.yaml` of a gokotlin project (`GoktModules.projectDir`).
  - **Import changes.** A document or PSI change listener on `.kt` files under `src/` notices changes to the set of `import go.…` lines. Debounce: run on save, at most one run in flight, coalesce repeats.
  - **Run.** Run `goktSync` in the background, through the existing `GoktSyncRunner` path (Build tool window, cancellable).
  - **Refresh.** Afterwards, refresh the VFS of `build/gokt/bindings` (and stdlib, `dependencies.txt`) recursively and synchronously enough that the indexer sees the new files. Re-import the Gradle project only when the set of source roots changed (`dependencies.txt` changed). No loop: the runner's existing `selfTriggered` guard.
  - **Settings.** A setting "Run goktSync when go.mod, gokt.yaml or go imports change", on by default.
- out: the content of the stubs (P-435).

## Acceptance criteria
- [x] `GoktSyncPlan`-style unit tests for the decision: which changes trigger a run, debounce/coalesce, no loop, and when a re-import happens.
- [x] A manual check list in docs/ide.md for the owner (IntelliJ 2026.2): add a `require`, then completion within seconds; add an `import go.crypto.sha256`, then `sha256.` resolves without a sync.
- [x] The plugin builds (`./gradlew -p intellij-plugin buildPlugin` or the repository's command) and its tests pass.
- [ ] docs/ide.md and the docs site (`start/` IDE page) are updated.

## Completion note
2026-12-21. Done (scout).

- `GoktAutoSyncPlan` / `GoktSyncQueue` (pure: trigger paths, import-set comparison, debounce / single flight / chain cap, re-import decision), `GoktAutoSync.kt` (project service, `AsyncFileListener` for go.mod / gokt.yaml, `FileDocumentManagerListener` for `import go.*` sets), `GoktSyncRunner.runAuto` (task, synchronous recursive VFS refresh, re-import only on changed `dependencies.txt` / new source roots, flagged self-triggered), setting `runSyncOnChange` (default on), `plugin.xml` registrations.
- Deviations: the docs-site (`start/` IDE page) text is proposed in the scout report, not edited (`../gokotlinDocs` is out of this tree's scope); the criterion stays open until the sentinel applies it. The listeners and the run are not exercised in a headless IDE (no platform test fixture in the plugin); checked by the manual list in docs/ide.md. No Q rows added.
- Verification: `mise exec -- ./gradlew -p intellij-plugin test buildPlugin` green (GoktAutoSyncPlanTest 15 tests).
