# S0-09d · Stdlib: Int/Long MIN/MAX_VALUE and Char.code as intrinsics

| Field | Value |
|---|---|
| Stage / WP | plan §5 risk "D1" (follow-up of S0-09) |
| Depends on | S0-09, S1-01 |
| Route | drone |
| Spec | docs/research/s0-09-int-folding.md; gokotlin-implementation-plan.md §2 D1 |

## Goal
Constants and members that cannot be written in Kotlin under D1 exist and are correct.

## Scope
- in: `Int.MAX_VALUE`/`MIN_VALUE` = `math.MaxInt`/`math.MinInt`, other primitive constants, `Char.code` = `int(r)` (rows 13, 14, 17); document in `docs/dialect.md` that Int literals above 2^31-1 stay Long (`val x: Int = 3_000_000_000` stays an error, use `.toInt()`)
- out: folding (S0-09a/b)

## Deliverables
- stdlib declarations, backend mapping, golden cases, dialect note

## Acceptance criteria
- [ ] `Int.MAX_VALUE` prints 9223372036854775807 and `Int.MAX_VALUE + 1` prints -9223372036854775808
- [ ] `'A'.code` prints 65
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Row numbers refer to the findings table in docs/research/s0-09-int-folding.md.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
