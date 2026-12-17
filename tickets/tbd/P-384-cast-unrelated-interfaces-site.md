# P-384 · `x as I` between unrelated interfaces as the site assertion (P-377 follow-up)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from the P-377 measurement) |
| Depends on | P-377 |
| Route | major (codegen: `InterfaceSites.candidate`) |
| Spec | `tickets/done/P-377-interface-cast-site-assertion.md` (completion note, known limits), Q880 in `docs/close_questions.md` |

## Goal
A test or cast from one interface to another that is not its subtype (`ip as InlineRejecter` of an `InlineParser`) is Go's per-site assertion, like the
forms P-377 covers, wherever Go accepts the assertion.

## Scope
- in: `InterfaceSites.candidate` accepts an interface operand whose interface is not a supertype of the target when Go cannot reject the assertion: Go
  reports an "impossible type assertion" only when the two method sets have a method of the same Go name with different signatures. Decide from the
  Go method sets of both interfaces (names after mangling, D22), not from the Kotlin names.
- out: the other P-377 limits (casts after a call in the same statement, loop conditions, top-level initializers).

## Deliverables
- golden `cast_interface_site_unrelated` (with `.escape`): unrelated interfaces as `is`, `as`, `as?`; a pair with a conflicting method keeps `rt.As`.

## Acceptance criteria
- [ ] golden as above; Go of the conflicting pair compiles.
- [ ] goktmark: `parser.allReject` without `rt.As[InlineRejecter]`; README `-gfm` profile without `runtime.assertE2I2` (was 1.06 % cum, `itabTableType.find` 1.51 % flat after P-377).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Measured by the sentinel on 2026-12-17 after merging P-377 (profile in the P-377 completion note).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
