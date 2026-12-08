# P-131 · Binder gaps: untyped constants, ctx.err(), time.After, iterator conversions, open classes as Go interface implementations

| Field | Value |
|---|---|
| Stage / WP | post-POC, open-questions triage 2026-12-08 |
| Depends on | — |
| Route | scout |
| Spec | docs/open-questions.md (Q429, Q440, Q441, Q418, Q164, Q201), CLAUDE.md Definition of Done |

## Goal
Go APIs that are awkward or unusable through the stubs today become natural to call.

## Scope
- in: an untyped Go constant gets the type of the field / parameter it is commonly used with or is usable there without `.toUShort()`-style conversions (Q429: `tls.VersionTLS13` into `MinVersion uint16`); `ctx.err()` usable as a nullable value instead of a throwing call (Q440, stub rule ADR-0009); `time.After` / channels of struct values bound (Q441); `iter.Seq` of elements that need a conversion (Q418); an open class implementing a Go interface (Q164); a Kotlin-built value of an aliased named Go type converted in nested positions (Q201)
- out: per-function annotations from Go docs

## Acceptance criteria
- [ ] e2e or golden per item, using the real stdlib packages named (`crypto/tls`, `context`, `time`, `iter`)
- [ ] ADR-0009 amended where a stub rule changes; `docs/dialect.md` § Go binding stubs + docs site `interop/` updated
- [ ] each listed Q row set to `resolved (P-131)`, `drop` with the documented reason, or split into a follow-up ticket
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
