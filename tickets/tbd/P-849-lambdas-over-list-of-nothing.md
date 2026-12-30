# P-849 · Lambdas over a `List<Nothing>`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.3 |
| Depends on | P-832 |
| Route | major |
| Spec | compiler/backend |

## Goal
A collection function with a lambda works on a `List<Nothing>`, whose lambda never runs.

## Scope
- `s3p0006` of `compareJvm -Pseed=3`, line 95: `sequenceOf(..).mapNotNull { .. }` whose elements are `Nothing`, then a function with a lambda: "type `(Nothing) -> Boolean` has no Go type". The message names a way out that works
- in: reduce the program first (`-Ponly=6 -PreduceFindings`); then lists, sets and sequences

## Acceptance criteria
- [ ] Golden; or, if the cost is out of proportion, a won't-fix proposal to the owner with the reason
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
