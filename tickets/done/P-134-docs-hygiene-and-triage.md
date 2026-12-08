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
- Date: 2026-12-08
- Summary: `docs/dialect.md`: the S1-S3 "Not yet" bullets rewritten to the current state (data, object, companion, value, sealed, `by` on interfaces, `is` in `when`, nullable collections and function types, `!!` on Go results now listed as working; `inner` classes, delegated properties other than `by lazy`, companion extensions, enum entry members, `joinToString` concatenation, `Float`/`Int.pow`/`roundToInt`/`kotlin.random`/`BigInteger` kept as not yet); the non-constant `step` bullet no longer names S4. `split("")` and the `UInt` width documented as owner decisions. Same for `UInt` and `split("")` in the docs site (`guide/strings.mdx`, `decisions/numbers.md`). Plan §2 D3 (UShort, `uint`, wrap) and D13 (`*[]T` for a shared MutableList) fixed; ADR-0003 names Go 1.26+ and ADR-0034. Docs site build: `content.config.ts` gets the `i18n` collection with `src/content/i18n/en.json`, a `src/pages/404.astro` replaces the Starlight 404 route (`disable404Route`), and `vite.build.chunkSizeWarningLimit` is 1600 for the Mermaid/ELK chunks. Open questions: 79 rows changed plus Q203 (26 resolved, 11 drop, 43 re-assigned: P-129 5, P-131 1, P-132 2, P-133 5, P-135 12, P-136 18). Tickets P-135 (coroutine papercuts) and P-136 (owner-run checks) created for the rows that had no open home; P-129 and P-132 Spec rows extended.
- Deviations from ticket/spec (+ ADR link): ADR-0002 (`ClassCastException` message) and ADR-0030 ("this ADR proposes" in an accepted ADR) left as written, Q438 says so. The diagnostic text "the run-time check arrives with S4" in `ForLoopsLowering.kt` is still there (compiler code, not this ticket); the docs now say the check is not built. Docs-site warnings: the chunk warning was not in the brief's list and was fixed too.
- Findings / open questions added to docs/open-questions.md: none new.
- Verification: `grep -n 'Not yet\|arrives with S' docs/dialect.md` -> only the genuinely missing items (lines 375, 473, 538, 623, 675, 726, 767, 824, 1673 and the non-constant step bullet). `NODE_USE_SYSTEM_CA=1 pnpm run publish` in ../gokotlinDocs -> exit 0, no WARN lines. Rescan of open-questions: no row points at a `tickets/done/` ticket without `resolved` / `drop` (the rows that name P-xx are tbd tickets). No goldens run: docs-only change, no compiler code touched.
