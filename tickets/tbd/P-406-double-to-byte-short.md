# P-406 · Double / Float toByte() and toShort() of NaN / out-of-range values (Q827)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta: silently wrong, open-questions triage 2026-12-19) |
| Depends on | — |
| Route | scout |
| Spec | row Q827 in docs/open-questions.md; docs/research/2026-12-open-questions-triage.md (class B) |

## Goal
`d.toByte()` / `d.toShort()` of a static `Double` / `Float` go through `toInt()` as Kotlin does (`(1.0 / 0.0).toByte()` is -1; today 0 from a plain `int8(d)`), like the `Number` form `rt.NumberToShort` already does. Check `toChar()` too (Q209 part 2).

## Acceptance criteria
- [ ] golden reproducing the triage case prints Kotlin's result (repro was `/tmp/triage/r/q827.kt`; copy it into the golden)
- [ ] Q827 moved to docs/close_questions.md; CHANGELOG `## Unreleased` / `### Fixed`
- [ ] Definition of Done (CLAUDE.md) satisfied
