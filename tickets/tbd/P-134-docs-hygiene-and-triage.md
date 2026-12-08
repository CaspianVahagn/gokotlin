# P-134 · Docs hygiene: stale dialect sections, plan §2, docs-build warnings, open-question statuses, UInt and split semantics

| Field | Value |
|---|---|
| Stage / WP | post-POC, open-questions triage 2026-12-08 |
| Depends on | — |
| Route | drone |
| Spec | docs/open-questions.md (Q213, Q433, Q436, Q438, Q472 + all rows whose disposition names a done ticket), CLAUDE.md Definition of Done |

## Goal
The user-facing docs and the open-questions table match the current compiler.

## Scope
- in: `docs/dialect.md` S1-S3 sections that still say "Not yet" / "arrives with S3-xx" (Q436); plan §2 D13 / D3 and ADR-0002 references (Q438); the two `pnpm run publish` warnings (Q433); owner decisions 2026-12-08: **`UInt` stays Go `uint` (64-bit), wraps at 2^64** (Q213 -> drop, documented in dialect.md § numbers and the docs site) and **`split("")` keeps Go semantics** (Q472 -> drop, documented with the Kotlin difference); every row whose disposition points to a done ticket (e.g. `post-POC P-35`, `P-28`, `P-37`, `P-49`) re-checked: `resolved (P-xx)`, `drop`, or moved to P-129..P-133
- out: new features

## Acceptance criteria
- [ ] `grep -n 'Not yet\|arrives with S' docs/dialect.md` only finds what is really missing
- [ ] no open-questions row points at a ticket in `tickets/done/` without being resolved or re-assigned; `pnpm run publish` without the two warnings
- [ ] each listed Q row set to `resolved (P-134)`, `drop` with the documented reason, or split into a follow-up ticket
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
