# P-180 · `import gokotlin.concurrent.Chan` names where `Chan` lives (GK-044)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-044"; P-162 completion note |

## Goal
`Chan` is declared in package `kotlin` and needs no import; an import by name from `gokotlin.concurrent` should say so instead of `Unresolved reference`.

## Scope
- in: the unresolved-import hint table (`LibraryNames`, P-162) maps `Chan`, `go`, `defer`, `select` to `kotlin` (no import needed)
- in: verify every public declaration of `gokotlin.concurrent` imports by name

## Acceptance criteria
- [x] diagnostic golden: `import gokotlin.concurrent.Chan` gives a message that `Chan` needs no import
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-044. Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `Chan`, `RecvChan`, `SendChan`, `go`, `defer`, `select`, `ptr` are declared in package `kotlin` (stdlib `gokotlin/Chan.kt`, `Interop.kt`), which every file imports; `gokotlin.concurrent` never had them, so `import gokotlin.concurrent.Chan` is unresolved by design. The P-148/P-162 hint now covers this: `LibraryNames.defaultImportPackageOf(name)` is derived from the stdlib sources (the public top-level declarations of the default-imported packages `kotlin`, `kotlin.annotation`, `kotlin.collections`, `kotlin.comparisons`, `kotlin.io`, `kotlin.ranges`, `kotlin.sequences`, `kotlin.text`; no hand-written table), and `Driver.unresolvedLibraryName` (now with the source root) adds `(Chan is in package kotlin, which every file imports: no import needed)` when the unresolved name is the last name of the import directive on that line (with an alias: `import kotlin.go as spawn`). Uses outside an import and package segments of an import keep the plain message. Every public declaration of `gokotlin.concurrent` imports by name: golden `concurrent_named_imports` imports all 28 names (no `.*`) and runs; `UnresolvedLibraryNameTest` checks that its import list equals `LibraryNames.namesOf("gokotlin.concurrent")`, so a new declaration needs a new import there. Diagnostic golden `chan_named_import` (hand-written `.err`). Docs: `docs/dialect.md` gokotlin.concurrent section (new bullet "Imports by name").
- Deviations from ticket/spec (+ ADR link): none. The hint is not limited to `Chan` / `go` / `defer` / `select`: any public name of a default-imported stdlib package gets it on an import line.
- Findings / open questions added to docs/open-questions.md: none
- Verification: `./gradlew goldenTest -Pcase=chan_named_import` and `-Pcase=concurrent_named_imports` PASS; `./gradlew :compiler:driver:test --tests gokotlin.driver.UnresolvedLibraryNameTest` 9/9 PASS; `./gradlew build` PASS (see P-184; same gate run).
