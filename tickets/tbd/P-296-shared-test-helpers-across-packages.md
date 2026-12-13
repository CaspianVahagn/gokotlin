# P-296 · Share test helpers across packages (GK-029)

| Field | Value |
|---|---|
| Stage / WP | genki findings (gokotlin-findings.md, re-verified v0.7.1-alpha) |
| Depends on | owner decision (2026-12-10 decision was "diagnostic only", Q505) |
| Route | research, then scout |
| Spec | docs/adr/0031-kotlin-test-and-gokt-test.md |

## Goal
A helper declared once for tests (`const val TEST_IMAGE`, a fake, a fixture builder) can be used from the tests of another package.

## Scope
- in: decide the mechanism and write an ADR. Candidates: a `src/testFixtures/kotlin` source set compiled into a normal (non-`_test.go`) Go package that only test builds import; an annotation `@TestShared` that moves a declaration into such a package; Go's `internal/testutil` convention
- in: `gokt test`, the Gradle plugin and the IDE stubs see the shared sources; production builds do not link them
- out: making `_test.go` declarations visible (Go forbids it)

## Acceptance criteria
- [ ] owner decision recorded (reopens the 2026-12-10 "diagnostic only" answer)
- [ ] ADR + e2e: two packages whose tests use one shared helper; `gokt build` of the program does not contain it
- [ ] `docs/dialect.md`, the P-159 diagnostic names the new way
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
GK-029 (major): genki keeps copies (`RunsTestSupport.kt`, `PluginsTestSupport.kt`, `EngineDockerTest.kt`, `TuiScreensTest.kt`). P-159 made each use a diagnostic. Q505.
