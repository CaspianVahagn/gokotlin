# P-198a · Re-measure the library header on master (cold + `gokt serve` warm, genki `app/`)

| Field | Value |
|---|---|
| Stage / WP | P-198 (ADR-0045 B') |
| Depends on | P-183 |
| Route | research |
| Spec | ADR-0045 amendment "Amended for P-198 (2026-12-14)"; docs/research/2026-12-p198-header-spike.md (Method, Numbers) |

## Goal
Numbers for the header's saving on current master, cold and warm, before the production work starts.

## Scope
- in: port the spike prototype (`docs/research/2026-12-p198-header-spike.prototype.patch`, no longer applies: Main.kt, Driver.kt, Session.kt changed) onto a tree copy; genki `app/` cold (one-shot JVM, `GOKT_SERVE=off`) and warm (`gokt serve`), A vs header, paired medians of interleaved rounds; per-phase split (frontend, backend, binding, go.mod completion).
- out: any production change (P-198b..f).

## Deliverables
- numbers appended to the spike note and to the ADR-0045 P-198 amendment ("measured gain")
- updated prototype patch (throwaway, not in the tree)

## Acceptance criteria
- [ ] cold and warm savings of the header on genki `app/` recorded with method and spread
- [ ] if the warm saving is not measurable (inside the spread), stop and report to the owner before P-198b
- [ ] the tree has no prototype code afterwards

## Notes
Run on a quiet machine (no other agents). Bench setup from the cost plan: `~/.cache/gokt-bench/` (`compare.sh`).
