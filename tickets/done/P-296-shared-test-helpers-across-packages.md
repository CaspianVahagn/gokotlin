# P-296 · Share test helpers across packages (GK-029)

| Field | Value |
|---|---|
| Stage / WP | genki findings (gokotlin-findings.md, re-verified v0.7.1-alpha) |
| Depends on | — (owner decision 2026-12-13: `src/testFixtures/kotlin` source set; reverses the 2026-12-10 "diagnostic only", Q505) |
| Route | scout |
| Spec | docs/adr/0031-kotlin-test-and-gokt-test.md |

## Goal
A helper declared once for tests (`const val TEST_IMAGE`, a fake, a fixture builder) can be used from the tests of another package.

## Owner decision (2026-12-13)
Mechanism: a `src/testFixtures/kotlin` source set, as Gradle's `java-test-fixtures`. It compiles to an ordinary Go package that only test builds import (Go's `testutil` convention); `gokt test`, the Gradle plugin and the IDE stubs include it, `gokt build` does not. Rejected: keeping the diagnostic only (helpers in main sources leak test dependencies into the production compile), an `@TestShared` annotation (moves a declaration away from where it is written, hard for the IDE).

## Scope
- in: decide the mechanism and write an ADR. Candidates: a `src/testFixtures/kotlin` source set compiled into a normal (non-`_test.go`) Go package that only test builds import; an annotation `@TestShared` that moves a declaration into such a package; Go's `internal/testutil` convention
- in: `gokt test`, the Gradle plugin and the IDE stubs see the shared sources; production builds do not link them
- out: making `_test.go` declarations visible (Go forbids it)

## Acceptance criteria
- [x] owner decision recorded (reopens the 2026-12-10 "diagnostic only" answer)
- [x] ADR + e2e: two packages whose tests use one shared helper; `gokt build` of the program does not contain it
- [x] `docs/dialect.md`, the P-159 diagnostic names the new way
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
GK-029 (major): genki keeps copies (`RunsTestSupport.kt`, `PluginsTestSupport.kt`, `EngineDockerTest.kt`, `TuiScreensTest.kt`). P-159 made each use a diagnostic. Q505.

## Completion note
- Date: 2026-12-13
- Summary: [ADR-0052](../../docs/adr/0052-test-fixtures.md). `src/testFixtures/kotlin` (a fixed convention, no `gokt.yaml` key) holds helpers for the tests of several packages. A fixture file is an ordinary Go file of the same Go package as its Kotlin package (`gen/q/Fixtures.go`, no rename, `internal` of `q` visible), written only by a test build: the native launcher lists the files in the compile request (optional member `fixtures`, format not bumped; `Resolve.kt` `fixtureSources`, `appSources`, `compiledSources`, debug sources, `uncompiledTests` for the binder in a build without tests), the JVM compile takes them (`CompileRequest.fixtures`, `ProjectLayout.fixtureSources`, `Driver.compile(fixtureSources)`), `gokt build` does not list them so `gen/` is pruned of them. `TestBoundary` (backend) gets the fixture files: a main source using a fixture, and a fixture using a test declaration, are errors at the use with the fix; the P-159 message names `src/testFixtures/kotlin`. The Gradle plugin adds the directory as a source root and as input of `goktTest` / `goktStubs`; `docs/ide.md` follows. Rejected (ADR): Go package `q/testfixtures`, build tag `gokttest`, `@TestShared`, diagnostic only.
- Deviations: a main source naming a fixture in a build without the tests gets `unresolved reference` (the fixture is not analysed there), the fixture message comes from `gokt test` (Q759, ADR Consequences). The docs site is not touched (brief; Q758).
- Findings: Q758..3 in `docs/open-questions.md`; Q505 moved to `docs/close_questions.md`.
- Tests: e2e `tests/e2e/test_fixtures` (packages `q`, `r`, tests of both use a `const val`, a fake class and a builder; after `go test` the runner (`E2eRunner.productionHasNoFixtures`) builds without tests, requires no fixture file in `gen/` and no fixture symbol in `go tool nm` of the program); `CliTest` "a test fixture is seen by the tests of every package ..." (both negative diagnostics, ordinary Go file, `gokt build` removes it) and the updated P-159 message; launcher `ResolveTest`; Gradle plugin test "goktTest compiles the test fixtures ...".
- Verification: see the scout report of the sentinel run (targeted: `e2eTest -Pcase=test_fixtures`, `:cli:test --tests gokotlin.cli.CliTest`, `-p gradle-plugin test --tests '*test fixtures*'`, `launcherSync`, `launcherCheck`).
