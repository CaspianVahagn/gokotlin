# P-243 · Fewer temporaries around nullable values: no `else` after a jump, no copy of a plain local, no `= nil`, `*v` after a nil check, temporaries renumbered

| Field | Value |
|---|---|
| Stage / WP | Readable Go output (owner request 2026-12-12, measured over 399 goldens / 74k lines and genki gen/ 259 files / 100k lines) |
| Depends on | P-242 (same lowering; run after it) |
| Route | major |
| Spec | `ExpressionToStatementLowering`, the elvis / safe-call lowering, `IrToGo` statement printing |

## Goal
The Go for `?.`, `?:`, `?: return`, `!!` reads like hand-written Go.

## Scope
- in: (1) `if c { ...; return } else { B }` → `if c { ...; return }; B` whenever the `if` branch cannot complete (return/panic/break/continue) — genki 188, goldens 16; (2) no `_tN := local` copy when the operand is a `val`, a parameter, or a `var` that cannot change during the expression — genki 180, goldens 224; (3) drop `_tN = nil` where `_tN` was just declared with its zero value — genki 222, goldens 240; (4) `rt.Deref(v)` directly after `if v != nil` (or in its non-nil branch) → `*v` — genki 91; (5) renumber `_tN` per function after lowering so they are dense (`_t1, _t2, ...`).
- out: map lookups (P-244), try/catch (P-246).

## Acceptance criteria
- [ ] each of the five counts reported before/after; (1), (3), (5) to zero, (2) and (4) to near zero
- [ ] `.out` of every golden unchanged; the `!!` NPE message and the safe-call single evaluation are kept (a golden with a side-effecting receiver)
- [ ] Definition of Done (CLAUDE.md) satisfied, in particular item 3 (readable output) and 4 (`//line` mappings stay correct)

## Notes
Seen in the docs pilot (DOC-05): `ShippingLabel`, `CustomerCity`, `ParsePort`.

Golden `.go` files change wholesale: regenerate with `-PupdateGolden`, but every `.out` (program output) must stay byte-identical, which is the behaviour check. `gokt/` (generated launcher) is regenerated with `./gradlew launcherSync`; `launcherCheck` must pass. Report before/after counts of the targeted patterns and total generated lines.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result (incl. before/after counts of the patterns below over tests/golden and genki's gen/)
