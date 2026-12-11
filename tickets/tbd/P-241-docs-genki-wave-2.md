# P-241 · Docs: goroutine exceptions, all `select` cases, `doctor` vs `setup`, the test-binary child process pattern, caches under `HOME`, documented limitations (GK-054, GK-066, GK-068, GK-070, GK-071, GK-081, GK-082, GK-094)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | P-231..P-240 (run last, to document their results too) |
| Route | major |
| Spec | `docs/dialect.md`, `../gokotlinDocs/src/content/docs/` (`reference/agents.mdx`, concurrency, testing, CLI pages) |

## Goal
The documentation covers the genki wave-2 surprises that need no compiler change.

## Scope
- in: GK-070: `go { }` bodies need their own try/catch, an exception leaving a goroutine ends the program (next to the Bubble Tea callback rule in agents reference). GK-071: list every `select` case (`onReceive`, `onReceiveOk`, `onSend`, `onDone`, `onAfter`, `onTick`, `default`) with the kotlinx name a reader may look for (`onTimeout` → `onAfter`). GK-081: `gokt doctor` never downloads; `gokt setup` does, else the first build. GK-066: testing guide: the test binary as a child process (`executable()` + `-test.run=^TestX$` + an env guard) in place of `TestMain`. GK-094: the JDK, jars and gokt-bind are cached below `$HOME/.gokt` (and Go's module cache below `$HOME/go`); a changed `HOME` downloads again. GK-068: `is List<*>` on `Any?` is not supported (S3-08) - document the workaround (test for the expected element classes). GK-054 / GK-082: no doc change, recorded as won't-fix in the index note.
- out: compiler changes.

## Acceptance criteria
- [ ] every item above is on the docs site (and `docs/dialect.md` where it is a dialect rule), examples run; `pnpm run publish` output committed in `documentation-static/` by the sentinel
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Won't fix (recorded here, no ticket): GK-054 rest (skip the copy of a local never used again: an escape analysis for one copy), GK-082 (smart cast vs `Condition is always 'false'` both come from Kotlin's own FIR analysis, unchanged by gokotlin; upstream), GK-094 (by design, documented).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
