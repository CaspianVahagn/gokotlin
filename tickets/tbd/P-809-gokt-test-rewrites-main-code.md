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
- [ ] In all nine showcase projects `git status` shows no changed file of the main sources after `gokt test`
- [ ] A test for it that needs no showcase
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by the final checks of P-514 (2026-12-29). 0.21.0-alpha writes the same bytes, so the migration did not cause it. No difference in behaviour is known: all tests and acceptance runs pass on both forms.

## Completion note
