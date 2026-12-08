# P-133 · Export-to-Go polish: internal, names of extensions and companions, api.txt gaps

| Field | Value |
|---|---|
| Stage / WP | post-POC, open-questions triage 2026-12-08 |
| Depends on | — |
| Route | scout |
| Spec | docs/open-questions.md (Q282, Q284, Q293, Q337, Q338, Q339, Q411, Q415, Q416, Q417, Q407, Q408), CLAUDE.md Definition of Done |

## Goal
A Kotlin library exported to Go has a surface a Go developer finds natural and stable.

## Scope
- in: `internal` not exported in multi-package libraries (Q284, Q337: decide with ADR-0030 #2); Go names of extension functions, generic members and companion members (Q293), `@GoName` following derived names (Q339, Q282); `api.txt` records promoted methods (Q411); export check from the Gradle plugin (Q338); `CoroutineScope` in public signatures, `@Throws suspend` from Kotlin callers (Q415-Q417); `@Throws` on generic functions (Q407); `@GoOverloads` variants visible to Kotlin callers or documented (Q408)
- out: new export targets

## Acceptance criteria
- [x] `tests/interop` cases for every changed rule, `./gradlew interopTest` green, `api.txt` of the interop fixtures re-dumped and reviewed
- [x] ADR-0030 amended for every changed decision; `docs/export.md` + docs site updated
- [x] each listed Q row set to `resolved (P-133)`, `drop` with the documented reason, or split into a follow-up ticket
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-08
- Summary: audit of the twelve rows against the code. Already implemented by earlier tickets and now resolved with a pointer: `internal` (ADR-0030 #2 A, `.gokt-marks`, `// internal`; Q284, Q337), `@GoName` as the user annotation with stub parameters rejected (Q282, golden `export_goname_invalid`), names kept per #14 (Q293, Q339), the Gradle export tasks build in export mode (Q338, P-82). New: `gokt-api` (`bind/internal/api/api.go`) lists the methods a struct gets from an embedded base (Q411), Go test `TestDumpPromotedMethods`, `tests/interop/export_api/api.txt` and `tests/interop/consumer/lib/api.txt` re-dumped, negative variant `api-negative/renamed-base-property`. Documented decisions: `CoroutineScope` as `*rt.Scope`, `MustCtx`, variants Go-only and no variants for exported `internal` functions (Q408, Q415, Q417).
- Deviations from ticket/spec (+ ADR link): ADR-0030 section 5 amended (promoted methods); no decision changed. Q407 (generic `@Throws`) and Q416 (timeout as `context.DeadlineExceeded`) are not small: split to P-139.
- Findings / open questions added to docs/open-questions.md: none new; Q282, Q284, Q293, Q337, Q338, Q339, Q408, Q411, Q415, Q417 resolved (P-133), Q407, Q416 split (P-139).
- Verification: see the scout report (interopTest 9/9, `go test ./...` in bind).
