# P-187 · Unresolved extension in a destructuring declaration: one error with an import hint instead of a cascade (GK-030 remainder)

| Field | Value |
|---|---|
| Stage / WP | genki findings, post 0.5.0-alpha (2026-12-10) |
| Depends on | P-162 |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | genki `docs/gokotlin-findings.md` GK-030 (partly fixed in 0.5.0-alpha), genki release notes L10 |

## Goal
`val (ctx, cancel) = background().withCancel()` without `import gokotlin.concurrent.withCancel` reports one `Unresolved reference 'withCancel'` with the import to add, not two `component1()/component2()` errors first.

## Scope
- in: suppress the COMPONENT_FUNCTION_MISSING follow-up errors whose receiver type is an error type of an unresolved call on the same declaration
- in: the unresolved-name hint (P-162 `LibraryNames`) covers extension functions of `gokotlin.*` libraries (`withCancel`, `withTimeout`, ...)

## Acceptance criteria
- [x] diagnostic golden with a hand-written `.err`: exactly one error, naming `import gokotlin.concurrent.withCancel`
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `Driver.destructuringOfUnresolved` (run before `unresolvedLibraryName`) drops the frontend's `Destructuring of type '??? (Unresolved name: X)' requires operator function 'componentN()'.` errors when an `Unresolved reference 'X'` of the same file sits at or after their position (the initializer; the receiver-less call `withCancel(x)` is reported at the same position), and the `Unresolved reference '<variable>'.` errors of the calls of the destructured variables (`defer { cancel() }`, `cancel()`) after the initializer up to the end of the declaration's block: the variables are read from the source (`val (a, b: T, _) =` before the initializer, also over line breaks; type arguments with commas are skipped), the block end by brace counting. `LibraryNames.extensionPackagesOf(name, receiver)` (frontend-bridge) lists the library packages that declare `name` as an extension of the receiver's class, from the shipped sources like P-148's table; `unresolvedLibraryName` adds `(import gokotlin.concurrent.withCancel)` to `Unresolved reference 'withCancel' on receiver of type 'Context'.` (also `withLock` on `Mutex`, `withTimeout`, ...). The recovered partial diff was kept (hint, componentN drop) and extended: it missed the `cancel()` follow-up error (found with the golden) and the same-position report of a receiver-less call.
- Deviations from ticket/spec (+ ADR link): none; the variables' calls are dropped too (needed for "exactly one error" in the realistic program with `defer { cancel() }`).
- Findings / open questions added to docs/open-questions.md: Q538 (receiver-less hint names the extension's import), Q539 (for-loop destructuring cascade `'Char'`), Q540 (text-based scope of the dropped variables).
- Verification: `./gradlew goldenTest -Pcase=destructuring_unresolved_extension` (new, hand-written `.err`, one error) PASS; `./gradlew :compiler:driver:test --tests '*UnresolvedLibraryName*'` 12/12 PASS; existing diagnostic goldens `unresolved_gokotlin_annotation`, `go_package_import_qualifier`, `chan_named_import`, `go_import_unbound`, `concurrent_named_imports` PASS. Docs: `docs/dialect.md` (gokotlin annotations / hint paragraph), docs site `guide/concurrency.mdx`, `reference/agents.md`, published.
