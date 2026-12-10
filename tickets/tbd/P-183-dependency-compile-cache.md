# P-183 · Do not recompile a dependency for every consumer (GK-042)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | P-175 |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-042"; ADR-0045 |

## Goal
A dependency's compiled Go and its bindings are cached (keyed by its sources and the compiler version) and reused by every consumer.

## Scope
- in: measure first (genki library 35 s, app first build 75 s); share the bind cache across projects of one workspace (P-169)
- out: anything that changes the gen/ layout without an ADR

## Acceptance criteria
- [ ] benchmark numbers before/after in the completion note (`scripts/bench-build.sh`)
- [ ] the second consumer's first build skips recompiling the unchanged dependency
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-042 (info). Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
