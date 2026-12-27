# P-683 · IntelliJ plugin: a module for a gokotlin project without Gradle

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling), 0.21.0-alpha |
| Depends on | P-682 |
| Route | major |
| Spec | docs/adr/0067-ide-model-without-gradle.md (accepted), P-465, docs/ide.md |

## Goal
Opening a project that contains a gokotlin directory without a Gradle build gives highlighting, completion, navigation and errors in its `.kt` files.

## Scope
- in: detection (also hidden directories such as `.genki/`; excluded and ignored directories skipped by the plugin itself), the prompt "Set up gokotlin in <dir>?" in a trusted project only, the answer stored outside the project, the work directory in the IDE's system directory, `gokt bind --out`, the module of the spike (`WorkspaceModuleFixture.kt` moves into the plugin) with test and fixture directories, added at every open, removed when a Gradle import covers the directory or the directory is gone
- out: refresh after a change (P-684), icons and docs (P-685)

## Acceptance criteria
- [x] The first, second, third and fifth criterion of P-465 (headless tests)
- [x] No Gradle process is started; no file in the project, `.idea/` or `*.iml` changes
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-27.

What the plugin does is in docs/ide.md, "A gokotlin directory without Gradle". Code: `GoktDirectoryScan` (search), `GoktDirectoryChoices` (answers, work directories), `GoktStandalone` (the service: one `check` that compares wish and state, the question, the run), `GoktStandalonePlan` (decisions and texts without the IDE), `GoktWorkspaceModules` (the module), `GoktStandaloneEvents` (file listener, menu entries).

- **Nothing runs without a yes:** trust and answer are asked for again right before each process. The answer is in the IDE's configuration by the real path of the directory. A `gokt-jvm` in a checkout above the project is not used for these runs.
- **ADR-0067 amended:** the spike's own entity source class would have kept the IDE from saving its cache of the project model. The modules use the platform's `NonPersistentEntitySource`.
- **Seam for P-684:** `GoktAutoSync` sends a directory that is set up to `GoktStandalone.bind` and every other to `goktSync`. Its triggers (`gokt.yaml`, `go.mod`, saved `import go.*`) already reach that way; the tests of P-684 are missing, and the texts of the settings speak of goktSync only.
- **Measured** (copy of `.genki/`, Go module cache warm, load average about 10, in the test IDE): first setup 10 to 17 s from open to module, indexes 1.6 to 3 s, first file 0.6 to 0.9 s; unchanged reopen 0.1 s to the module, indexes 0. The `gokt bind` behind it: 13.6 s and 1195 MB (largest child process) the first time, 2.0 s and 52 MB unchanged (measured alone, load average 22).
- **Not tested:** a real IDE window, the Go plugin's modules (the outer module of the tests is a plain one or Gradle's), build 262, Windows and macOS.
- Q1430 (no question in a Gradle project that is never imported), Q1431 (a closed question comes again at the next open).
- The docs site has nothing yet: its text belongs to P-685, the release that has the feature.

Verification: `./gradlew -p intellij-plugin test` with `GOKT_STANDALONE_PROJECT=<copy of .genki>`: 156 tests pass. Without that variable `testTheProjectOfTheEnvironment` checks nothing.
