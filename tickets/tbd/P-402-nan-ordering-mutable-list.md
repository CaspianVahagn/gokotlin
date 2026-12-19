# P-402 · NaN ordering of MutableList<Double> sort / sortDescending / sortedBy / maxOrNull (Q497)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta: silently wrong, open-questions triage 2026-12-19) |
| Depends on | — |
| Route | scout |
| Spec | row Q497 in docs/open-questions.md; docs/research/2026-12-open-questions-triage.md (class B) |

## Goal
NaN is ordered as Kotlin orders it (as `DoubleArray` already does): `[1.0, NaN, 3.0, 2.0].sortDescending()` is `[NaN, 3.0, 2.0, 1.0]`, `sort()` and `sortedBy` put NaN last, `maxOrNull()` is NaN. Today: unsorted, NaN first, `[1.0, NaN, 3.0]`, `3.0`. Check `Float` and `minOrNull` / `maxOf` too.

## Acceptance criteria
- [ ] golden reproducing the triage case prints Kotlin's result (repro was `/tmp/triage/r/q497.kt`; copy it into the golden)
- [ ] Q497 moved to docs/close_questions.md; CHANGELOG `## Unreleased` / `### Fixed`
- [ ] Definition of Done (CLAUDE.md) satisfied
