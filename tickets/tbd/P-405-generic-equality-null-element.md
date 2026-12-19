# P-405 · Generic == of a null and an empty list element (Q822)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta: silently wrong, open-questions triage 2026-12-19) |
| Depends on | — |
| Route | major |
| Spec | row Q822 in docs/open-questions.md; docs/research/2026-12-open-questions-triage.md (class B) |

## Goal
Generic `fun <T> same(a: T, b: T) = a == b` called as `same<List<Int>?>(null, emptyList())` is false (today true: a nil slice is compared by its Go value). Also `listOf<List<Int>?>(null) == listOf(emptyList())` must stay false (it is today). Needs the nullness of `T` at run time for erased generics (type descriptor or a nil-vs-empty distinction in `rt.Equals` for nullable collection elements).

## Acceptance criteria
- [ ] golden reproducing the triage case prints Kotlin's result (repro was `/tmp/triage/r/q822.kt`; copy it into the golden)
- [ ] Q822 moved to docs/close_questions.md; CHANGELOG `## Unreleased` / `### Fixed`
- [ ] Definition of Done (CLAUDE.md) satisfied
