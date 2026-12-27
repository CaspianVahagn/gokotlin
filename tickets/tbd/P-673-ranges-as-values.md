# P-673 · `xs?.indices` is refused: a range is no Go value

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md (ranges, P-440); Q1422 |

## Goal
A range that may be null, and `xs?.indices` in its usual forms, compile.

## Evidence
`println(xs?.indices)`, `xs?.indices?.forEach { }` and `for (i in xs?.indices ?: return)` of a list or array that may be null: `unsupported: type kotlin.ranges.IntRange?` (the last one `for loop over kotlin.ranges.IntRange`). A range is no Go value (P-440), so this needs ranges as values in the type mapping, or a lowering of the safe call to the loop. Split off P-672.

## Acceptance criteria
- [ ] Goldens with the output of JVM Kotlin, normal and `--prod`
- [ ] Q1422 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
