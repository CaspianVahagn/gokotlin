# P-159 · Diagnostic: a test-source declaration referenced from another package (GK-029)

| Field | Value |
|---|---|
| Stage / WP | driver / testing, genki findings 2026-12-10 |
| Priority | high (gokt accepts, `go test` fails) |
| Depends on | — |
| Route | scout |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-029"; owner decision 2026-12-10: diagnostic only this round |

## Goal
`gokt build` / `gokt test` report `error: 'TEST_IMAGE' is declared in the tests of genki.dsl.docker; test declarations are not visible to other packages (Go _test.go)` at the reference's `.kt:line:col`, instead of letting `go test` fail with `undefined: docker.TEST_IMAGE`.

## Scope
- in: any reference (call, property read, type use, import) from a source in Go package A to a declaration that lives in a test source of a different Go package B. Same-package references stay allowed.
- out: making such declarations visible (build-tagged shared file): new ticket if wanted later, add a Q row.

## Acceptance criteria
- [x] an e2e or driver test with two packages reproduces the error with the message above; same-package test helpers still work
- [x] `docs/dialect.md` testing section names the rule; docs site testing page; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `compiler/backend/.../TestBoundary.kt` (IR visitor before any lowering, the pattern of `LibraryBoundary`), run by `Driver.compileOnce` when the build has one Go package per Kotlin package (`packages`, i.e. `gokt build` / `gokt test`). A test file is a source in `testSources` or a file with a `@Test` function (`TestLowering.hasTests`, the same detection as the lowering). Every use in a file of another Go package (import path of `PackageTarget`) of a declaration of a test file is an error at its `.kt:line:col`: `'TEST_IMAGE' is declared in the tests of hello.util; test declarations are not visible to other packages (Go _test.go)`. Covered: calls, constructor calls (also delegating / enum), property access (getter, field), callable references, `object`, enum entries (`'Mode.FAST'`), class literals, `is`/`as`, supertypes, explicit and inferred call type arguments, declared types of variables, parameters, fields and function results with their type arguments; members are named `'Fixture.doubled'`. Same-package uses (the tests of one package) are allowed. `CliTest` "a test declaration used from another package is an error at each use, the tests of one package share their helpers (P-159, GK-029)": `gokt test` passes with same-package helpers, then fails with the errors at lines 11-16 of the cross-package test and generates nothing. Docs: `docs/dialect.md` Testing, docs site `guide/testing.mdx`.
- Deviations from ticket/spec (+ ADR link): an `import` of a test declaration is not reported by itself (the IR has no imports and an unused import produces no Go); each use is. No ADR (a new diagnostic, no rule change).
- Findings / open questions added to docs/open-questions.md: Q505 (shared test helpers via a build tag; a main source using a test declaration of its own package)
- Verification: see the P-163 note: `./gradlew build` PASS (incl. `:cli:test` with the new case), `e2eTest` PASS (23 passed, 0 failed).
