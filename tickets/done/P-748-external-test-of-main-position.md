# P-748 · An external test of the `main` package is refused without a position, or accepted against the documentation

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`@file:GoExternalTest` in the package of `main` is one diagnostic with file, line and column.

## Evidence
Found by the docs check of 2026-12-27.

`Main.kt`: `fun answer() = 42; fun main() {}`; the test file: `@file:GoExternalTest`, `class M { @Test fun m() { assertEquals(42, answer()) } }`. Error: `package <default package> (external tests) uses package <default package>, the program's main package...`, without `file:line:col`. Without a use of `main` it is accepted as `package main_test`, while docs/dialect.md says the annotation is not allowed there.

## Scope
- in: the check at the annotation, whether or not `main` is used
- out: —

## Acceptance criteria
- [x] Golden `.err` with position; the message names the way out
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: One diagnostic at the annotation in `ExternalTests.apply` for a test of the `main` package, used or not.
- Deviations from ticket/spec: none
- Findings / open questions added: none
- Verification: golden test_external_of_main; ExternalTestPackagesTest: pass
