# P-401 · Closed world under `--prod`: single-implementation calls as direct calls (ADR-0057 kind (b), later (c))

| Field | Value |
|---|---|
| Stage / WP | post-beta candidate (performance); parked 2026-12-19 by the owner's acceptance of ADR-0057 |
| Depends on | P-379 (phase 2: `--prod` shape) |
| Route | major |
| Spec | docs/adr/0057-closed-world-prod-build.md (Decision: what is closed, what prod changes, libraries, gate, risk); docs/research/2026-12-closed-world-prod-build.md |

## Goal
Under `gokt build --prod`, a call on a receiver whose static class has exactly one implementation `K` in the build is a direct call on `K` (goktmark: -1.4 to -2.2 % alone, -6.4 to -10.2 % together with PGO).

## Why parked
ADR-0057 (accepted): PGO first; build this only when a CPU-bound program needs the extra points. Reopen by moving the ticket to `tickets/tbd/`.

## Scope (when reopened)
- in: closed set from the lowered IR of the program and every library compile; the "never closed" list of ADR-0057; import-graph check; helper for an unexported `K`; nil-receiver semantics equal to the interface call (Q991); Q990 (exported marker methods); golden runner dev/prod comparison; goktmark parity in both modes. Kind (c) decided tests as a follow-up.
- out: kind (a) (no site in the sample projects).

## Acceptance criteria
- [ ] per ADR-0057 "Gate"
- [ ] Definition of Done (CLAUDE.md) satisfied
