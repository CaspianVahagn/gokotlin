# P-835 · `flatMap` with a `Sequence` as the result

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.3 |
| Depends on | P-832 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`println(listOf(1, 2).flatMap { sequenceOf(it) })` prints `[1, 2]` as on the JVM. Today: "Cannot infer type for type parameter 'R'" (0.22.0-alpha too).

## Scope
- in: the overloads of `flatMap`, `flatMapTo`, `flatMapIndexed` whose lambda returns the other kind: `Iterable` with a `Sequence`, `Sequence` with an `Iterable`; the ones for arrays and maps as in Kotlin
- in: the inferred type of the calls that compile today stays (P-832: which overloads carry `@OverloadResolutionByLambdaReturnType` decides it)

## Acceptance criteria
- [ ] Golden with the output of the JVM, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-832 (2026-12-29), an old gap.

## Completion note
