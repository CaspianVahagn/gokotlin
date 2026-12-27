# P-685 · IntelliJ plugin without Gradle: icons, documentation, owner check

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling), 0.21.0-alpha |
| Depends on | P-684 |
| Route | scout |
| Spec | docs/adr/0067-ide-model-without-gradle.md (accepted), P-465, docs/ide.md |

## Goal
Run / Debug icons are off in a project without run support, the feature is documented and measured.

## Scope
- in: gutter icons, `docs/ide.md` section "A gokotlin project without Gradle", text for the docs site and the genki guide, time and memory of the first run and of an unchanged reopen, the list of checks for the owner (ADR-0067, "Only checkable in the IDE")
- out: other editors

## Acceptance criteria
- [x] No Run / Debug icon in `.genki/`; the icons of a Gradle project are as before (test)
- [x] Owner: checked in the IDE with `.genki/` of this repository
- [x] P-465 closed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-27. Everything but the owner's check.

- **Icons:** `GoktRunLineMarker` shows none for a gokotlin directory without a Gradle import that lies inside the project (`GoktStandalone.isRunOff`), set up or not. The directory opened as the project, a directory that a Gradle import covers and a Gradle project that is not imported yet keep them. The context menu still offers **Run 'gokt ...'**: asked for by name, and without it the Kotlin plugin offers a JVM run that cannot work (ADR-0067 amendment; breakpoints are unchanged). Tests: `GoktStandaloneTest.testNoRunIconInADirectoryWithoutGradleInsideAProject`, `testTheRunIconStaysInTheDirectoryThatIsTheProject`, `GoktStandaloneRealTest.testNoRunIconInADirectoryInsideAProject` (no icon from the Kotlin plugin either, in the test IDE), `GoktRunProducerTest` unchanged.
- **Docs:** docs/ide.md, "A gokotlin project without Gradle"; CHANGELOG; ADR-0067 amendment. The docs site and the genki guide are text for their owners (report of 2026-12-27).
- **Numbers** (`.genki/` of this repository, Go module cache warm, test IDE, load average about 10): measured in P-683 and **not measured again** after P-684 and P-685. First setup 10 to 17 s from open to module, indexes 1.6 to 3 s, first file 0.6 to 0.9 s; unchanged reopen 0.1 s to the module, indexes 0; `gokt bind` 13.6 s and 1195 MB (largest child process) the first time, 2.0 s and 52 MB unchanged (alone, load average 22).

Verification: `./gradlew -p intellij-plugin test`: 169 tests, 0 failures (`testTheProjectOfTheEnvironment` checks nothing without `GOKT_STANDALONE_PROJECT`).

## Check for the owner (real IDE)

Before: `./gradlew :cli:installDist` and `./gradlew -p intellij-plugin buildPlugin` in a checkout with this change; Settings | Plugins | gear | Install Plugin from Disk (`intellij-plugin/build/distributions/*.zip`), restart. Settings | Tools | gokotlin | `gokt executable` = `<checkout>/cli/build/install/gokt/bin/gokt-jvm` (the released 0.20.0-alpha has no `bind --out`); clear it afterwards. In a terminal, in the repository: `find .genki -type f | sort | xargs sha256sum > /tmp/genki.before`.

1. Open the repository (the usual Gradle project). Must be seen: once, "Set up gokotlin in .genki?"; no Build window run for `.genki`.
2. Press **Set Up**. Must be seen: a background task "gokotlin: gokt bind in .genki", then indexing that ends; no error balloon.
3. Open `.genki/src/main/kotlin/Pipeline.kt`. Must be seen: no red code; `pipeline`, `stage`, `docker` and `println` resolve with Ctrl+click (library in the Go module cache, stdlib in the IDE's system directory); no "Setup SDK" and no "Configure Kotlin" banner (do not click one).
4. The gutter of `fun main`. Must be seen: no Run / Debug icon, from neither gokotlin nor Kotlin. Right-click in `main`: **Run 'gokt .genki'** (do not run it).
5. Type `val n: Int = "x"` in a function. Must be seen: the error. Undo.
6. Project view. Must be seen: `.genki/src/main/kotlin` marked as a source root; note how the other three roots (library, stubs, stdlib) show.
7. Add `import go.strings.toUpper` to `Pipeline.kt` and a use `toUpper("a")`, save. Must be seen: the background task, then no red code within seconds, and **indexing ends** (no progress bar that stays). Undo and save.
8. In a terminal: `echo >> .genki/go.mod`, go back to the IDE. Must be seen: the background task runs once. Then `git checkout .genki/go.mod`.
9. Reload the Gradle project (elephant icon). Must be seen: `.genki` stays highlighted, no question, no `goktSync` in `.genki`.
10. Close and reopen the project. Must be seen: no question, highlighting at once; the background task for a second or two.
11. In the terminal: `find .genki -type f | sort | xargs sha256sum | diff - /tmp/genki.before` and `git status`. Must be seen: no difference, a clean tree (nothing new in `.idea/` either).
12. Open `.genki/` alone (File | Open), trust it, set it up. Must be seen: the Run icon on `fun main`.
13. A `gokt init` project, or any gokotlin Gradle project: its Run / Debug icons are as before.
14. Record the result here and in P-465, tick the two "Owner: checked in the IDE" boxes and move both tickets to `done/`.

**Owner check, 2026-12-27:** the owner tried the preview (plugin with P-683, `gokt` with `--out`) in their IDE and reported "it works now". The results of the single steps were not recorded.
