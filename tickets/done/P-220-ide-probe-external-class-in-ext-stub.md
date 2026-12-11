# P-220 · IDE probe: `Modifier 'external' is not applicable to 'class'` in the `gokotlin.concurrent` ext stub

| Field | Value |
|---|---|
| Stage / WP | found while writing genki's 0.6.0-alpha notes (after the batch freeze) |
| Depends on | P-189 |
| Route | major |
| Spec | docs/ide.md, docs/adr/0038-stdlib-ext-sources.md |

## Goal
A project that uses `gokotlin.concurrent` analyses with zero errors in the IDE / `-PideProbe`.

## Scope
- in: `./gradlew -PideProbe --continue :compileKotlin` on any project whose sources use `gokotlin.concurrent` reports `build/gokt/bindings/gokotlin-ext/concurrent/Concurrent.kt:120:1 Modifier 'external' is not applicable to 'class'.` (`external class Group`, source `stdlib/ext/concurrent/Concurrent.kt`). Same text in 0.5.0 (pre-existing). Make the IDE-facing stub valid JVM Kotlin (e.g. emit it without `external` for the IDE root, or another declaration form), without changing what `gokt build` compiles.
- in: extend the P-189 TestKit fixture to use `gokotlin.concurrent`, so its "zero `e:` lines" check covers ext stubs.
- out: other ext packages unless they show the same error (check all of `stdlib/ext`).

## Acceptance criteria
- [x] `-PideProbe` on genki (copy) and on the extended fixture: zero `e:` lines.
- [x] `gokt build` output unchanged for a `gokotlin.concurrent` golden/e2e case.
- [x] Definition of Done (CLAUDE.md).

## Completion note
- Date: 2026-12-11
- Cause: the extension files below `<bindings>/gokotlin-ext/` are both the input of gokt (Wasm-style analysis, ADR-0001: `external class` is valid) and an IDE source root analysed as Kotlin/JVM (ADR-0010), where `external class` is `WRONG_MODIFIER_TARGET`. The generated binding stubs suppress exactly that (`StubGenerator.FILE_SUPPRESS`, ADR-0010 decision 5, honoured with `-Xdont-warn-on-error-suppression`, which the plugin sets); the hand-written `external class Group` in `stdlib/ext/concurrent/Concurrent.kt` did not.
- Summary: `stdlib/ext/concurrent/Concurrent.kt` adds `WRONG_MODIFIER_TARGET` to its `@file:Suppress` (with a comment). No rewritten IDE-only copy: the IDE and gokt keep reading the same file. All of `stdlib/ext` checked: `http/Http.kt` declares nothing `external` and shows no error in the probe (genki imports both). The P-189 TestKit test's library (`shop/store/Store.kt`) now uses `gokotlin.concurrent` (`Mutex.withLock`, `group { go { } }`, so a call into the hand-written `Group` is analysed too) and star-imports every package under `stdlib/ext` (read from the directory, so a new extension is covered without a test change); after the probe it asserts that `build/gokt/bindings/gokotlin-ext/<name>/*.kt` exists for each, so the zero-errors check is not vacuous.
- Deviations from ticket/spec (+ ADR link): none; the fix is the "another declaration form" option of the scope (the source carries the suppression, not a separate IDE copy). Recorded as the ADR-0038 amendment "Amended in P-220".
- Docs: `docs/ide.md` (checklist item 4, one sentence), ADR-0038 amendment. Docs site: no page describes the extension stubs or this error; no change needed (the fix removes a false IDE error).
- Findings / open questions added to docs/open-questions.md: Q577 (only the TestKit probe, outside `check`, analyses the extension sources as Kotlin/JVM).
- genki (rsync copy in /tmp, genki itself untouched; `pluginManagement { includeBuild(<checkout>/gradle-plugin) }`, version removed from the root `plugins { }`, `gokotlin { goktHome; bindDir }` on the checkout in the three build scripts): `-PideProbe --continue :compileKotlin :app:compileKotlin :hello-genki:compileKotlin` before: 3 `e:` lines, `build/gokt/bindings/gokotlin-ext/concurrent/Concurrent.kt:120:1 Modifier 'external' is not applicable to 'class'.` in each of `:`, `:app`, `:hello-genki`; after: 0 `e: file:` lines; the only `e:` lines left are the documented JVM backend failure `Class kotlin/ranges/ClosedRange is not found` (docs/ide.md, ADR-0010), i.e. every project passed the frontend.
- Verification (2026-12-11, targeted; the sentinel runs the full gate):
  - `./gradlew :cli:installDist` PASS
  - `./gradlew -p gradle-plugin test --tests '*P-189*'` PASS; mutation check: with the suppression removed (and `--rerun`) it FAILS at the probe with `shop/build/gokt/bindings/gokotlin-ext/concurrent/Concurrent.kt:123:1 Modifier 'external' is not applicable to 'class'.` and the same for `shop/app` (file restored, CLI reinstalled)
  - `./gradlew goldenTest -Pcase=<c>` for all 17 cases that import `gokotlin.concurrent` / `gokotlin.http` (chan_named_import, chan_named_import_formatting, concurrent_context, concurrent_coroutine_interop, concurrent_group, concurrent_named_imports, concurrent_select, concurrent_suspend_bridge, concurrent_sync, destructuring_unresolved_extension, ext_moved_names, ext_star_imports_together, go_value_chain, http_dsl, http_dsl_server, http_dsl_smoke, sync_withlock_readable): 17/17 PASS, no `.go` / `.err` golden changed
  - `./gradlew e2eTest -Pcase=concurrent_fanout` PASS
  - `./gradlew :stdlib:checkStdlibExt --rerun` PASS (no warning from the extension files: the suppression gives no `ERROR_SUPPRESSION` warning in gokt)
