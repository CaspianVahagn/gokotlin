# P-809 · `gokt test` writes other Go for the main code than `gokt build`

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | major |
| Spec | docs/dialect.md, docs/spec (test builds) |

## Goal
The Go files of the main sources are the same after `gokt build` and after `gokt test`. Today the names and values of the test sources have an effect on them, so a project that commits `gen/` has changed files after a test run, and the tested code is not quite the shipped code.

## Scope
- in: find out for each of the three forms below which declaration of the tests has the effect
- in: names of the main code do not depend on the test sources; where a clash in one Go package is real, the name of the test gives way
- in: `.gokt-marks` gets entries of the test sources (`internal goktmark TESTDATA`); decide whether they belong in the file
- out: the `*_test.go` files themselves

## Seen in the showcase
- `gokt-physics/gen/cmd/demo/Arena.go`: the local `wood` is `wood_`
- `eva-absolute-monitor/gen/eva/scan/DemoScan.go`: the constant `miB` is written as `1048576`
- `gokt-mqqt/gen/mqqt/store/Sqlite.go`: one more temporary, `_t1 := filter`, before `codec.QosOf(qos)`

## Acceptance criteria
- [x] In all nine showcase projects `git status` shows no changed file of the main sources after `gokt test`
- [x] A test for it that needs no showcase
- [x] Definition of Done (CLAUDE.md) satisfied: all but the docs site, whose text is in the report

## Notes
- Found by the final checks of P-514 (2026-12-29). 0.21.0-alpha writes the same bytes, so the migration did not cause it. No difference in behaviour is known: all tests and acceptance runs pass on both forms.

## Completion note

2026-12-29.

- Causes:
  - `miB`: `ConstReferences` gives a folded constant its name back only when the name is unique, and counted the constants of the tests.
  - `wood`: the locals of a property initializer were named without their file (`nameLocals` asked the root expression, which is no declaration), so they kept away from the names of the tests too.
  - `_t1 := filter`: `CalleeEffects` kept its answer on the function for all later passes. A fixture asked about `Qos.of` in an early pass, when its body still had stdlib calls, and got "may do anything".
  - Found on the way: a declaration of a test or fixture could take the Go name of a private or overloaded main one (`limit_2`, `point_2`); fixtures counted as main code everywhere (P-336 knew the test files only); a package of tests or fixtures alone made the main code export its `internal` names; a `LinkedHashMap` in a test added an import to main files with `encoding/json`; `.gokt-marks` had entries of tests and fixtures.
- Design:
  - `SourceLayers` (backend): main, fixtures, tests. `GoNaming` names a Go package layer by layer, so a later layer gives way. Locals, imports, qualifiers and the export of `internal` ask the layers up to the one of the file.
  - `ConstReferences` looks at the constants of the layers a file can see. A main source that names a constant of a fixture still gets the reference, found in the FIR, so the error of P-296 stays.
  - The warning about a renamed test declaration says that a name of the tests gives way.
  - The answers of `CalleeEffects` belong to one pass (`CalleeAnswers`). The driver gives the frontend the main sources first.
  - `.gokt-marks` lists declarations of the main sources only: `gokt api-dump` never reads test files, and a build has no fixtures.
- What stays different, on purpose (`docs/dialect.md`, "Testing"): a helper that only a test needs next to a main declaration; main code that has to change to stay correct (a test class that keeps a `vararg` array); the export of `internal` names when a test package needs it.
- `gokt build` writes fewer temporaries in some places, because the answers are those of the current pass: two files of gokt-physics. No golden changed.
- Tests: `TestSourcesIndependenceTest` (10 new), e2e `test_fixtures` compares every file of `gokt build` with the one of the test build.
- ADR-0047 has an amendment.
- Verification: `build` and `test` of all nine showcase projects with the new CLI: all tests pass, no main file and no `.gokt-marks` changed by `test` (89 new test and fixture entries); full `goldenTest` 1244 passed; `goldenProdTest` 1229 passed, 15 skipped; `e2eTest` 49 passed; `:compiler:backend:test` 53, `:compiler:driver:test` 355 (2 skipped), `:compiler:frontend-bridge:test` 95, `CliTest`, `ExportTest`, `DependenciesTest` 84, 0 failed. `goldenProdTest` and the driver and bridge tests ran before the last change of `ConstReferences` (only used with tests or fixtures); `TestSourcesIndependenceTest`, `CliTest`, `goldenTest`, `e2eTest` and the showcase after it. Not run: `launcherCheck`, the Gradle plugin tests, `leakTest`, benchmarks.
