# P-404 · GoError passed to a Go any parameter is the Go error, not the rt wrapper (Q797)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta: silently wrong, open-questions triage 2026-12-19) |
| Depends on | — |
| Route | major |
| Spec | row Q797 in docs/open-questions.md; docs/research/2026-12-open-questions-triage.md (class B) |

## Goal
`sprintf("read: %v", io.EOF)` prints `read: EOF` and `%w` wraps the Go error itself (today `read: GoError: EOF` and `%!w(*rt.GoErrorBase=...)`): a `GoError` (and a Kotlin exception wrapping a Go error) that goes into a Go parameter of type `any` is unwrapped as for a parameter typed `error` (`rt.ErrorOf`). Decide what a non-Go Kotlin exception becomes there (it is not an `error` value unless it implements one).

## Acceptance criteria
- [ ] golden reproducing the triage case prints Kotlin's result (repro was `/tmp/triage/r/q797.kt`; copy it into the golden)
- [ ] Q797 moved to docs/close_questions.md; CHANGELOG `## Unreleased` / `### Fixed`
- [ ] Definition of Done (CLAUDE.md) satisfied
