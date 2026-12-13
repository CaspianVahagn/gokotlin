# P-307 · Test fixtures of a `path:` dependency in the consumer's test build, or a message that says why not (GK-115)

| Field | Value |
|---|---|
| Stage / WP | genki findings (gokotlin-findings.md, v0.8.0-alpha) |
| Depends on | — (owner decided 2026-12-13: option A) |
| Route | scout |
| Spec | ADR-0052 (P-296), ADR-0045 (dependencies); Q759 |

## Goal
A test of `app/` that calls `genki.testkit.gitIn` (a fixture of its `path: ..` dependency) either compiles, or gets a message naming the fixture, instead of a bare `Unresolved reference 'testkit'`.

## Scope
- in, option A (**owner decision 2026-12-13**, as Gradle's `testFixtures(project(..))`): `gokt test` of a consumer also compiles the `src/testFixtures/kotlin` of its `path:` dependencies (not of `module:` dependencies, which ship without them: `gokt export` has no fixture); the fixtures land in the dependency's Go packages as in its own test build; ADR-0052 amendment (decision 2 widened); Gradle plugin and IDE source roots follow
- out, option B (not chosen): keep ADR-0052 and add the P-159-style hint on `unresolved reference` when a fixture file of a dependency declares the name: `'gitIn' is a test fixture of the dependency .. (src/testFixtures/kotlin); fixtures are not part of a dependency`
- out: fixtures of `module:` dependencies

## Acceptance criteria
- [x] ADR-0052 amendment records option A (owner 2026-12-13); a consumer test that names a fixture of a `module:` dependency gets a message saying module dependencies ship without fixtures
- [x] e2e or driver test with a library + consumer pair for the chosen option
- [x] `docs/dialect.md`, docs site `guide/testing.mdx` (Q758 pending there too)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Genki keeps copies in `app/src/test/kotlin/genki/cli/TuiScreensTest.kt` (GK-115). The import-cycle message seen alongside was clear, no action.

## Completion note
- Date: 2026-12-13
- Summary: option A. `Resolve.kt` `withFixtures`: in a test build each direct `path:` dependency's `src/testFixtures/kotlin` files are appended to that library's `sources` (digest, binder, `appSources` follow) and kept in `ResolvedLibrary.fixtureSources`; the request's `fixtures` lists them with the project's own (`allFixtureSources`), so the driver's `TestBoundary` treats them as fixtures. `ProjectLayout.of` keeps them out of the project's own sources. Gradle plugin: the fixture directory of each `path:` library is a source root (unless the library is a module of the build) and an input of `goktTest` / `goktStubs`. ADR-0052 amended, `docs/dialect.md`, `docs/ide.md`.
- Deviations: a consumer test that names a fixture of a `module:` dependency still gets the frontend's `unresolved reference` (no message): Q763.
- Findings: Q763, Q764 in `docs/open-questions.md`. Docs site: `guide/testing.mdx` fixtures section (with Q758), `decisions/` page of ADR-0052.
- Tests: e2e `library_dependency_tests` (library fixture `fixtureCart` using the library's `internal` constructor, used by the consumer's test; a `gokt build` without tests prunes it, checked by hand), launcher `ResolveTest`, Gradle plugin test "goktTest compiles the test fixtures of a path dependency ... (P-307)".
- Verification: `launcherSync`, `launcherCheck`, `:cli:test --tests gokotlin.cli.BindSetupTest`, `e2eTest -Pcase=library_dependency_tests`, `-p gradle-plugin test --tests '*path dependency*' --tests '*test fixtures*'`.
