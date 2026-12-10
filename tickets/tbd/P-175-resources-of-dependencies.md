# P-175 · `@GoEmbed` resources of a dependency go with its code (GK-039, blocker)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-039"; ADR-0041 (embed), ADR-0045 (dependencies), P-145, P-149 |

## Goal
A library's `@GoEmbed` patterns resolve against the declaring project's `src/main/resources`, and the matched files are copied next to that package's Go in the consumer's `gen/`.

## Scope
- in: resolve `@GoEmbed` patterns against the resources of the project that declares the annotation (path or module dependency, P-145)
- in: copy the matched files below the package directory in the consumer's `gen/` (Go embed rule); the build digest includes them
- in: `gokt export` follows the same rule; until fully covered, a diagnostic names the dependency and its resources directory
- out: a shared compiled-dependency cache (P-183)

## Acceptance criteria
- [ ] golden or e2e: a library with `@GoEmbed("migrations")` used by an app via `dependencies: - path:`; the app builds and reads the embedded files
- [ ] the same through `module:` dependencies, or a diagnostic naming the gap
- [ ] a dependency without resources and a consumer with its own resources keep working (ADR-0041)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-039. Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
