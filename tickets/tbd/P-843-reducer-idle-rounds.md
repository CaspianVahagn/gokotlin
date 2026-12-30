# P-843 · The reduction of findings ends when nothing gets smaller

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | - |
| Route | scout |
| Spec | see scope |

## Goal
`compareJvm -PreduceFindings` ends a few rounds after the last smaller program.

## Scope
- in: tests/runner `compare/Reducer.kt`. On 2026-12-30 two programs of seed 2 were as small as they got after 14 rounds; 26 more rounds followed without any change (rounds of 2 programs, 9 min in all)
- in: say at the end where the small programs are (`build/compare-jvm/reduced`)

## Acceptance criteria
- [ ] `-Pseed=2 -Ponly=679,938 -PreduceFindings` gives programs of the same size (before P-842 is fixed, or with other findings) and ends at most 3 rounds after the last change
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
