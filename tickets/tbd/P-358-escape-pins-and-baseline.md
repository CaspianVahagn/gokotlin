# P-358 · Escape regression guard: `.escape` pins for the rt helpers, per-project baseline of the escape report

| Field | Value |
|---|---|
| Stage / WP | post-POC (P-338 recommendation) |
| Depends on | P-338 (static part), P-331 (`.escape` stage) |
| Route | drone |
| Spec | docs/research/2026-12-alloc-leak-smells.md#recommendation-escape-budget-in-goldentest |

## Goal
The "no hidden allocation" guarantees of P-331 that are not pinned yet cannot regress unnoticed, without a brittle global budget.

## Scope
- in: `.escape` pins (stable across Go 1.26 and 1.27: check both) for `rt.NotNil` / `NotNilSlice` / `NotNilMap` (`!... escapes to heap` for the call site), `rt.Opt` boxing at a Go boundary, and a `Pair` that is destructured from a non-inline function once P-349 lands (pin written then).
- in: `scripts/gen-escape-report.sh` output of goktmark and gokt-realword, regenerated with the current compiler and rt, stored as `docs/research/escape-baseline-<project>.txt` (the table only, no sites); compared by the sentinel after a batch that touches lowerings. Informational, not part of `goldenTest` or `check`.
- out: a global per-golden budget (rejected in the P-338 note: goldens are `println`-heavy and the counts depend on the Go version).

## Deliverables
- new `tests/golden/<case>/<case>.escape` files (+ the golden programs), two baseline files, a line in `docs/research/2026-12-alloc-leak-smells.md` pointing at them.

## Acceptance criteria
- [ ] `./gradlew goldenTest` green with the new pins on Go 1.26 and 1.27; each pin fails when the helper is made to allocate (try once by hand).
- [ ] the baselines are reproducible: `scripts/gen-escape-report.sh <gen>` twice gives the same bytes.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Run after a regeneration of the sample projects (genki's `gen/` was stale at P-338, realworld used rt v0.9.0-alpha).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
