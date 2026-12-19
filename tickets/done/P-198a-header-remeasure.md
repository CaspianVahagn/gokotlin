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
- [x] cold and warm savings of the header on genki `app/` recorded with method and spread
- [x] if the warm saving is not measurable (inside the spread), stop and report to the owner before P-198b
- [x] the tree has no prototype code afterwards

## Notes
Run on a quiet machine (no other agents). Bench setup from the cost plan: `~/.cache/gokt-bench/` (`compare.sh`).

## Completion note (2026-12-19)
- Summary: the spike prototype was ported by hand onto a tree copy (switch in `Gokt.compile`, timers in `Driver.compileOnce` and `Pipeline.run`; the JVM no longer binds) and genki `app/` measured cold (`GOKT_SERVE=off gokt-jvm build --no-cache`, 10 interleaved A / H rounds) and warm (one `gokt serve` daemon, 3 + 3 warm-up builds, 12 interleaved rounds). The header saves **1.46 s of frontend cold and 0.69 s warm** (paired medians, every round positive; warm spread 0.62 to 0.80 s); with the library's share of the backend a production header build is about **3.5 s of 15.1 s (23 %) cold and 1.7 s of 7.1 s (24 %) warm** faster. The warm saving is far outside the spread: the stop condition is not met, P-198b may start. Binding is now 1.4 s cold (P-229; was 8 s), so the library is the larger share than in the spike.
- Deviations: the prototype's interface-member stub `= TODO()` made `fun f() {}` of an interface a `Nothing` function (an error in the header); the port writes `{ TODO() }` for a block body. The backend of H is estimated from A's numbers (the consumer side is P-198c), as in the spike.
- Findings added: none. No production change; `git diff --stat` shows docs and the patch only.
- Files: `docs/research/2026-12-p198-header-spike.md` (section "Re-measure on master 2026-12-19 (P-198a)"), `docs/research/2026-12-p198-header-spike.prototype.patch` (replaced by the port; applies with `git apply` to master of 2026-12-19), `docs/adr/0045-gokotlin-library-dependency.md` ("Measured gain" in the P-198 amendment).
- Verification: measurement only; `git apply --check` of the new patch on the clean copy -> applies; `git status` shows no source change.
