# P-367 · Private SCREAMING_CASE constants get a readable Go name

| Field | Value |
|---|---|
| Stage / WP | post-POC (readable Go) |
| Depends on | — |
| Route | drone |
| Spec | plan §3.2 (Go naming), `GoNames.kt` |

## Goal
`private const val MAX_CHILD_RUNE_SCAN = 4` is `maxChildRuneScan` (unexported camel case) in Go, not `mAX_CHILD_RUNE_SCAN`; exported stays as it is today (check and document).

## Acceptance criteria
- [ ] golden `naming_screaming_case` (private / internal / public const and val, a clash with an existing camel-case name gets the usual suffix).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Seen in goktmark GM-09 generated Go.
