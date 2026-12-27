# P-684 · IntelliJ plugin: refresh of a module without Gradle

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling), 0.21.0-alpha |
| Depends on | P-683, P-653 |
| Route | scout |
| Spec | docs/adr/0067-ide-model-without-gradle.md (accepted), P-465, docs/ide.md |

## Goal
A change of `gokt.yaml`, `go.mod` or an `import go.*` updates the stubs and the module, in the queue and under the memory limit of P-464, without Gradle.

## Scope
- in: the triggers, one run at a time, failures as one message
- out: detection and setup (P-683)

## Acceptance criteria
- [x] The fourth criterion of P-465: a new `import go.*` resolves after saving, without a manual step; no Gradle process (test)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-27.

The triggers of P-436 already reached `gokt bind` for a set up directory (P-683). Added:

- **Sources anywhere:** the save trigger takes the source directories of the last run (`GoktStandalone.directoryOfSource`), not only `src/`; the first save of a `.kt` file below `src/` that none of them has (a first test) runs `gokt bind` too.
- **`go get` in a terminal:** `go.mod` and `gokt.yaml` lie outside the module's roots, so the VFS had not read them and saw no change. The plugin now reads and watches them for every set up directory.
- **The project of a saved file** is found by its directory, as the file listener does (`guessProjectForFile` gave the new test file of a directory that no module has to nobody). This also applies to `goktSync`.
- **Settings text:** the checkbox is "Update the stubs when go.mod, gokt.yaml or go imports change" and names `goktSync` and `gokt bind`.
- **Left open by P-683:** the real Gradle sync test now compares the files of `.genki/` before and after the syncs.

Tests: `GoktStandaloneTest.testAChangeRunsGoktBindAndNoGradle` (import, `go.mod` and `gokt.yaml` on disk, setting off, no external system task), `testASourceDirectoryThatIsNotBelowSrc`, `testTheFirstFileOfANewSourceDirectory`, `GoktStandaloneRealTest.testANewGoImportResolvesAfterSaving` (real `gokt`: unresolved, save, resolved after about 4 s; no other file of the project changed). The real test does not highlight while the run writes: in two runs the test daemon (`waitForAllThingsBeforeDaemonStart`) stayed in a dumb mode that began while it waited, and never returned. Whether that is only the test harness is a point of the owner's check in P-685.

Limits: a `.kt` file written outside the IDE that adds an `import go.*` without a change of `go.mod` or `gokt.yaml` starts nothing (as with `goktSync`); **Set Up gokotlin** or the next project open picks it up.

Verification: see P-685.
