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
- [x] `-Pseed=2 -Ponly=679,938 -PreduceFindings` gives programs of the same size (before P-842 is fixed, or with other findings) and ends at most 3 rounds after the last change
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-30
- Summary: the endless rounds came from steps that change nothing: a part in parentheses replaced by what it holds gets its parentheses again, and that "smaller" program had the finding every time, so the count of idle rounds started again. A program as the current one is no candidate now; only a program that is smaller (fewer pieces, then less text) goes on; `PATIENCE` is 3 (was 6); the run ends with the directory of the small programs. `Reducer` takes the comparison as a function, so that a test can stand in for it.
- Deviations: the findings of seed 2 (679, 938) are fixed by now, so the first criterion is checked with a unit test with an artificial check (`CompareJvmTest`, "a reduction ends a few rounds after the last smaller program") and a real reduction of two known findings of seed 1 (138, 789, their lines taken out of `known.txt` for the run and put back). Their sizes before and after the change were not compared.
- Verification: the test fails without the two conditions of `Reducer.kt` (more than 5 runs); `./gradlew :tests:runner:test` successful; `compareJvm -Pseed=2 -Ponly=679,938 -PreduceFindings`: 2 the same; `compareJvm -Pseed=1 -Ponly=138,789 -PreduceFindings` without their known lines: sizes 24 and 62 from round 14, end in round 16.
