# S0-08 · `docs/dialect.md` skeleton + ADR template

| Field | Value |
|---|---|
| Stage / WP | S0.6 (plan) |
| Depends on | — |
| Route | drone |
| Spec | gokotlin-implementation-plan.md §2, docs/spec/00-decisions.md |

## Goal
User-facing dialect reference exists and every later ticket has a place to record behaviour changes.

## Deliverables
- `docs/dialect.md` (new): intro (Kotlin dialect, Go semantics), table D1–D22 copied from plan §2, one empty section per POC stage (S1–S5) with "not yet implemented" markers, "Unsupported" section (reflection, JVM APIs, Sequences in POC)
- `docs/adr/0000-template.md` (new): Status, Context, Decision, Consequences, Alternatives rejected
- `docs/adr/README.md` (new): numbering rule, index table

## Acceptance criteria
- [x] D1–D22 identical in meaning to plan §2
- [x] ADR index lists 0001 (S0-01), 0002 (S3-06), 0003 (S3-13), MutableList ADR (S2-03) as "planned"
- [x] Definition of Done (CLAUDE.md) satisfied (golden part n/a)

<!-- On completion: append below, then `git mv` this file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: Created `docs/dialect.md` (intro, D1–D22 table copied verbatim from plan §2, "Not yet implemented" sections for S1–S5, "Unsupported in 0.1.0" section), `docs/adr/0000-template.md` (Status, Date, Context, Decision, Consequences, Alternatives rejected), and `docs/adr/README.md` (numbering rule, index with 0001–0004 as Planned). Removed `docs/adr/.gitkeep`. Replaced the `NNNN-mutablelist-representation` placeholder with `0004-mutablelist-representation` in `tickets/tbd/S2-03-collections-core.md` (two occurrences, nothing else touched).
- Deviations from ticket/spec (+ ADR link): none. Stage sections use the plan's stage labels (S1 to S5), each with the "Not yet implemented (ticket S1-xx…)" marker. The ADR template has no table, so only the two markdown tables in the new files were checked for pipe counts.
- Findings / open questions added to docs/open-questions.md: none.
- Verification:
  - `grep -c '^| D' docs/dialect.md` → 22
  - Pipe-count check per table row: `docs/dialect.md` 24 rows (header, separator, 22 data rows) all with 6 fields; `docs/adr/README.md` 6 rows all with 6 fields.
  - `grep -n mutablelist-representation tickets/tbd/S2-03-collections-core.md` → both occurrences now `0004-`.
