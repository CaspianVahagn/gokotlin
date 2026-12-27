# P-631 · `maxBy` / `minBy` of one element calls the selector

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib), 0.20.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
`maxBy`, `minBy` and their `OrNull` forms do not call the selector for a single element, as in Kotlin.

## Evidence (reproduced in lane C, 2026-12-26; found by P-630)
`listOf(1).maxBy { println("sel"); it }` prints `1` on the JVM, `sel` and `1` here. The same for `minByOrNull` and for a map with one entry.

## Scope
- in: `maxBy` / `minBy` / `maxByOrNull` / `minByOrNull` of every receiver

## Acceptance criteria
- Golden with the output of JVM Kotlin: dropped, won't fix (owner, 2026-12-26)
- [x] Definition of Done (CLAUDE.md) satisfied: documentation only

## Completion note
- Date: 2026-12-26
- Summary: closed by design (owner decision): documented in `docs/dialect.md`, the docs site and the won't-fix list of `CHANGELOG.md`. No code change.
