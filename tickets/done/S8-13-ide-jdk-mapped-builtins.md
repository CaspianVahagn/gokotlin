# S8-13 · IDE: the module JDK maps `kotlin.String` / collections to `java.lang` / `java.util` (false red errors)

| Field | Value |
|---|---|
| Stage / WP | S8.4 (plan), follow-up of S8-03 (ADR-0010) |
| Depends on | S8-03 (S8-09 if the fix goes into the plugin) |
| Route | research → scout |
| Spec | docs/adr/0010-ide-analysis-model.md, docs/ide.md#IntelliJ plugin |

## Goal
IntelliJ shows no false errors in gokotlin sources or `stdlib/src`: the `:ide-*` and `:stdlib` modules are analysed without a JDK, as `gokt` and the `-PideProbe` compile do.

## Finding (2026-12-02, user report + probe)
- IDE, `tests/e2e/gin_sqlite/.../app/web/Handlers.kt:34`: `body.title.isEmpty()` is `Unresolved reference 'isEmpty'`; `stdlib/src/kotlin/String.kt:9` is red: `Class 'String' is not abstract and does not implement abstract member: fun subSequence(p0: Int, p1: Int): CharSequence!`. `gokt build` / `run` and the e2e test are fine.
- Cause: the IDE does not apply `-no-jdk` (a CLI argument); it analyses against the module SDK (the Gradle toolchain, JDK 25). K2 then maps `kotlin.CharSequence` / `String` / `Iterable` / `Collection` to `java.lang` / `java.util` and adds their members (the `!` platform type in the message), which clash with `stdlib/src`.
- Reproduced without the IDE: removing `-no-jdk` from the IDE-module arguments in `build.gradle.kts` and running `./gradlew -PideProbe :ide-e2e-gin_sqlite:compileKotlin` prints exactly these errors (plus `Method 'iterator()' is ambiguous` and `Unresolved reference 'isEmpty'` in `stdlib/src/kotlin/collections/Aggregates.kt`). With `-no-jdk` the probe has 0 `e: file:` lines, so ADR-0010's probe check cannot see this class of IDE-only error.

## Scope
- in: find a way for the `:ide-*` / `:stdlib` modules to have no JDK in IntelliJ that survives a Gradle sync. Candidates to evaluate, cheapest first:
  1. Gradle model: a module SDK of "none" from the import (e.g. no `jvmToolchain`, `idea` plugin settings, a Kotlin target without JDK such as a metadata-only / common source set);
  2. the gokotlin plugin (S8-09): after sync, clear the module SDK of the modules `GoktModules` detects (`ProjectDataImportListener` or similar), or another Kotlin IDE extension that drops the JDK;
  3. a manual step in `docs/ide.md` (Project Structure, module SDK `<No SDK>`) only as a fallback, with how long it survives.
- in: an IDE-side check the probe cannot replace (plugin test with `BasePlatformTestCase` + `myFixture.checkHighlighting` on a fixture with `-no-jdk` semantics, or a documented manual check).
- out: the S8-06 Gradle-plugin model as a whole (S8-06); debugger work (S8-11).

## Deliverables
- the fix (build script and/or `intellij-plugin/`), ADR-0010 amended or a new ADR
- `docs/ide.md`: the rule and, if a manual step remains, the step

## Acceptance criteria
- [ ] In IntelliJ 2026.2.3, after a Gradle sync, `stdlib/src/kotlin/String.kt` and `tests/e2e/gin_sqlite/src/main/kotlin/app/web/Handlers.kt` show no errors; `"x"[0]` is a `Byte`; Ctrl+click on `isEmpty` opens `stdlib/src/kotlin/String.kt` (user verification)
- [ ] the ADR-0010 table rows (io_writer, http_server, json, third_party, cli-hello, golden/debug cases) still analyse cleanly
- [ ] `./gradlew check :cli:test e2eTest --rerun-tasks --no-build-cache` green; `-PideProbe` unchanged
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Q187. ADR-0010 verified resolution of `println` / `uppercase` / stubs, which the JDK does not shadow; members of mapped classes (`String.isEmpty`, `length`, collection `iterator`) were not checked.
- The Kotlin IDE reads the module SDK from the Gradle import (`jvmToolchain(25)` in `build.gradle.kts`, the `configure(...ideModules...)` block).

## Completion note
- Date: 2026-12-02
- Summary: the gokotlin IntelliJ plugin sets the module SDK of the analysis modules (`<root>.ide-*[.main|.test]`, `<root>.stdlib.*` when `ide-*` modules exist) to none after every Gradle import (`ProjectDataImportListener` via `<projectListeners>`) and at project startup (`ProjectActivity`): `GoktModuleSdk.kt`, `plugin.xml`. Option 1 (Gradle model): the SDK comes from the IDEA model's `javaLanguageSettings.jdk` (toolchain, else Gradle JVM); the `idea` DSL has no "no SDK" value and a JDK-less Kotlin target means a KMP rewrite of 157 modules / probe / stubs: not attempted. Option 3 (manual `<No SDK>`) kept as a documented fallback; a sync resets it.
- Deviations from ticket/spec (+ ADR link): docs/adr/0014-ide-modules-without-jdk.md, ADR-0010 amended.
- Findings / open questions added to docs/open-questions.md: Q187 resolved (GUI check pending).
- Acceptance: criterion 1 (IDE: String.kt / Handlers.kt clean, `"x"[0]` is Byte, Ctrl+click) is a manual step, written to docs/ide.md as pending user verification; criterion 2: no build change, probe unchanged (0 `e: file:` lines for gin_sqlite); criterion 3 green; criterion 4 docs/ide.md, ADR-0014, plugin README.
- Verification: `./gradlew -p intellij-plugin test buildPlugin` green (`GoktModuleSdkTest`, 4 tests, heavy fixture; tests the SDK logic only: the light/heavy fixture cannot set `-Xstdlib-compilation`, so "K2 maps no JDK classes" and the import hook firing are not covered headlessly); `./gradlew -PideProbe :ide-e2e-gin_sqlite:compileKotlin` 0 `e: file:`; `./gradlew check :cli:test e2eTest --rerun-tasks --no-build-cache` BUILD SUCCESSFUL.
- User verification (2026-12-02): the IDE errors are gone. Side effect: the "Project JDK is not defined / Setup SDK" banner on gokotlin files (Q189).
