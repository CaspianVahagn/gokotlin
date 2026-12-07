# P-101 · `goktSync`: one Gradle task for a complete project sync, run by the IntelliJ plugin after every Gradle sync

| Field | Value |
|---|---|
| Stage / WP | post-POC (owner request 2026-12-07, found while updating gokt_playground to 0.2.0-alpha.7) |
| Depends on | S8-06 / ADR-0026 (Gradle plugin), P-97 (IntelliJ sync listener), P-91 (configuration cache): all done |
| Route | scout |
| Spec | docs/ide.md (Gradle plugin task table, `goktStubs` "a sync does not run tasks", Q223); ADR-0026; ADR-0010 |

## Goal
After a version bump or a changed `import go.*` / `import gokotlin.<ext>.*`, one action brings a gokotlin project up to date: `./gradlew goktSync`, and in IntelliJ nothing at all, because the gokotlin IntelliJ plugin runs `goktSync` after each Gradle sync.

## Why
Today a user has to know and run `goktStdlib goktStubs goktBuild` (+ `goktApiCheck` when `api.txt` exists) by hand, then sync again; an IntelliJ sync never runs tasks (Q223), so after an upgrade the IDE shows stale or missing `go.*` stubs until someone remembers. The playground update of 2026-12-07 needed a hand-written aggregate task in `build.gradle.kts`.

## Scope
- in:
  - **Gradle plugin** (`gradle-plugin/src/main/kotlin/gokotlin/gradle/GokotlinPlugin.kt`): register `goktSync` (group `gokotlin`) depending on `goktStdlib`, `goktStubs`, and, when `runTasks` is on (`afterEvaluate` block), `goktBuild`; plus `goktApiCheck` only when `api.txt` exists (same condition as the existing `check` wiring). Configuration-cache compatible (P-91), up to date when nothing changed.
  - **IntelliJ plugin** (`intellij-plugin/`): after a Gradle sync of a project that has gokotlin modules (`GoktModuleSdk.isGoktProjectModule`, hook next to `GoktSdkImportListener.onImportFinished`), run `goktSync` in the background through the external-system task API (visible in the Build tool window, cancellable), then refresh the VFS of `build/gokt/bindings`, `build/gokt/stdlib` and `gen/`. A setting in Settings | Tools | gokotlin (`GoktSettings`), default on: "Run goktSync after Gradle sync". No loop: the run must not trigger another sync; if the bindings / stdlib directories did not exist at sync time (first open of a fresh clone, so the source roots are missing), trigger exactly one re-import after `goktSync`, and only then.
  - **Scaffold and docs:** `gokt init` README template mentions `goktSync`; `docs/ide.md` task table and the "run goktStubs once, sync" instructions become "sync; the plugin runs goktSync (or `./gradlew goktSync`)"; Q223 updated; docs site `start/ide.md`, `start/commands.md`, `reference/agents.md` (one line), republished.
- out: upgrading the version itself (plugin line + `go get rt@...`; a `gokt upgrade` command would be its own ticket); the gradle-idea-ext `afterSync` trigger (not needed once the IntelliJ plugin does it; note it in docs/ide.md as the option without the plugin, together with IntelliJ's "Execute After Sync" on the task).

## Deliverables
- `goktSync` registration + TestKit test in `gradle-plugin/src/test` (task graph contains the four tasks; without `api.txt` no `goktApiCheck`; second run up to date; configuration cache reused)
- IntelliJ: after-sync runner + setting + test in `intellij-plugin/src/test` (listener decides to run only for gokotlin projects, respects the setting, at most one re-import)
- template, `docs/ide.md`, docs site pages; `docs/open-questions.md` Q223 disposition updated

## Acceptance criteria
- [x] `./gradlew goktSync` in a scaffolded project (`gokt init`) runs stdlib, stubs, build (and api check with `api.txt`) and is up to date on the second run, configuration cache entry reused
- [x] `./gradlew -p gradle-plugin check` green with the new TestKit tests
- [ ] IntelliJ: opening a fresh clone of a scaffolded project and syncing ends with stubs resolved (no red `go.*` imports) without any manual task; with the setting off nothing runs; no sync loop (`./gradlew -p intellij-plugin test buildPlugin` green, manual check described in docs/ide.md "Manual check") (automated part done; manual IDE check pending owner verification)
- [x] docs updated (ide.md, init README template, docs site), site republished
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- The playground already carries a hand-written `goktSync` in its `build.gradle.kts`; after this ticket it must be removed there (the plugin task would clash with the same name). Mention that in the release notes of the version that ships P-101.
- `goktBuild` is registered in `afterEvaluate` only when `runTasks` is true: wire `goktSync`'s dependency by name lazily (`dependsOn(provider)` / `tasks.matching`) so the task exists in both cases.
- The IntelliJ plugin must not require the gradle-idea-ext plugin in user builds.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-07
- Summary: `goktSync` (group gokotlin) registered in `GokotlinPlugin.kt` outside `afterEvaluate` (depends on `goktStdlib`, `goktStubs`; `goktBuild` and, with `api.txt`, `goktApiCheck` added by the `afterEvaluate` block, so the task exists with `runTasks` off). IntelliJ: `GoktSyncRunner.kt` (`GoktSyncPlan.decide` pure, `GoktSyncRunner` via `ExternalSystemUtil.runTask`, id `GRADLE` as a `ProjectSystemId` so the plugin needs no Gradle-plugin dependency), hooked into `GoktSdkImportListener.onImportFinished`; setting `runSyncAfterImport` ("Run goktSync after Gradle sync", default on) in `GoktSettings`. One re-import only when `build/gokt/bindings` / `build/gokt/stdlib` were missing at import time; a flag makes that import's own finish event a no-op. Init README template and `Main.kt` template comment name `goktSync` (launcher resources regenerated by `launcherSync`), `docs/ide.md` (task table, new section "goktSync after a sync", manual check), Q223 resolved, docs site pages `start/ide`, `start/commands`, `interop/bindings`, `reference/agents` republished.
- Deviations from ticket/spec (+ ADR link): none. `goktBuild` is wired by `tasks.named("goktBuild")` inside the same `afterEvaluate` that registers it.
- Findings / open questions added to docs/open-questions.md: none (Q223 closed). The IntelliJ manual check (fresh clone, sync, no red `go.*`) is PENDING OWNER VERIFICATION, steps in docs/ide.md "goktSync after a sync"; the runner glue (`ExternalSystemUtil.runTask`, re-import) is not covered by an automated test, only the decision logic.
- Verification: `./gradlew :cli:installDist` ok; scaffold with `gokt-jvm init --local-rt` into a temp dir, `./gradlew goktSync --configuration-cache` twice: first stdlib/bind/stubs/build ran, second all UP-TO-DATE and "Reusing configuration cache."; `./gradlew -p gradle-plugin check` green (new TestKit test); `./gradlew -p intellij-plugin test buildPlugin` green (GoktSyncRunnerTest 7 tests); `./gradlew launcherSync` then `./gradlew launcherCheck` green; `./gradlew build` green; docs site published.
