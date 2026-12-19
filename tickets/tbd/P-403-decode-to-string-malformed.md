# P-403 · decodeToString() of malformed UTF-8 replaces with U+FFFD (Q745)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta: silently wrong, open-questions triage 2026-12-19) |
| Depends on | — |
| Route | scout |
| Spec | row Q745 in docs/open-questions.md; docs/research/2026-12-open-questions-triage.md (class B) |

## Goal
`byteArrayOf(-1, 65).decodeToString() == "\uFFFDA"` is true, as on the JVM (each malformed sequence becomes U+FFFD; Go `strings.ToValidUTF8` semantics differ for runs: check the JVM rule per malformed byte). Today the byte is kept. Also `String(bytes)` / `decodeToString(start, end)` forms; update dialect.md (Bytes).

## Acceptance criteria
- [ ] golden reproducing the triage case prints Kotlin's result (repro was `/tmp/triage/r/q745.kt`; copy it into the golden)
- [ ] Q745 moved to docs/close_questions.md; CHANGELOG `## Unreleased` / `### Fixed`
- [ ] Definition of Done (CLAUDE.md) satisfied
