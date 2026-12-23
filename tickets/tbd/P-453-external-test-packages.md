# P-453 · External test packages (`package a_test`), so that a fixture package may import the package under test

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; gokt-mqqt finding MQ-008, split from P-451) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md#testing-p-45-adr-0031 |

## Goal
A test of package `a` can use a fixture package that imports `a` (`src/testFixtures/kotlin/mqqt/testkit` importing `mqqt.codec`, used by the tests of `mqqt.codec`).

## Analysis (P-451)
Every Kotlin test is generated into the Go package of the Kotlin package it declares, so the fixture's import of `a` closes a cycle (`packageProblem`, `Driver.kt`). Go's answer
is `package a_test`, which may import `a` and every package that imports `a`. It is not a change of the package clause only:

- **Opt-in.** Per file (`@file:GoExternalTest`, a new annotation of the stdlib) is the safe form; deciding it from the imports would change the Go package of a test silently.
- **One Kotlin package, two Go packages.** Every place that keys on `packageFqName` to decide "same Go package" (`PackageTarget` per Kotlin package: the import qualifiers in
  `IrToGo` / `GoNames` / `ClassCodegen` / `GoPackageQualifierLowering`, `TestBoundary`, `packageProblem`) needs the target per *file*, and the references from the external file
  to `a` are cross-package ones (qualified, exported).
- **Visibility.** What the file uses of `a` must be exported in Go. `public` is; `internal` is exported only when the project has several Kotlin packages, and `private` top
  level declarations and `internal` in a one-package project are not: they need a diagnostic at the use in Kotlin terms. The export decision is made by naming, which must see
  the external file as another package (also so that `internal` of `a` becomes exported when only such a test reads it, which changes names).
- **Shared test helpers.** A test-only declaration of `a` (`_test.go` of the internal test package) is visible to `a_test` in Go only when exported; `TestBoundary` needs the rule.
- Test names (`Test<Name>`), `TestMain`-free process tests and the `.gokt-marks` stay per directory.

Estimate: more than a day (naming and the codegen qualifiers), so not done inside P-451.

## Scope
- in: the opt-in, the codegen and naming changes, diagnostics for what `a_test` cannot see, docs.
- out: —

## Acceptance criteria
- [ ] The gokt-mqqt fixture layout works (`mqqt.codec` tests using `mqqt.testkit`, `mqqt.auth` tests using the DSL of `mqqt.config`): e2e case.
- [ ] A use of a declaration that Go does not export to `a_test` is a diagnostic at the use.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Workaround until then (documented): move the helpers that need nothing of `a` into their own package, or write the test in the package that imports `a` (gokt-mqqt
`src/testFixtures/kotlin/mqqt/testutil/TestUtil.kt`, `src/test/kotlin/mqqt/config/AclTest.kt`).

Noticed in the docs pass (2026-12-23): a Kotlin test package that is itself named `a_test` ends in `gokt: internal error: the compiler generated Go that does not type-check` (`gen/a_test/AddTest_test.go`: `"ordertest/gen/a" imported and not used`, `a.Add undefined`). Go reads the `_test` suffix of a package name in a `_test.go` file as an external test package. It needs a diagnostic or another Go package name, also before this ticket is done.
