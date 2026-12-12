# P-247 · KDoc as Go doc comments; constants in the form the author wrote (`1 << 10`, `1_000_000`, `0o700`)

| Field | Value |
|---|---|
| Stage / WP | Readable Go output (owner request 2026-12-12, measured over 399 goldens / 74k lines and genki gen/ 259 files / 100k lines) |
| Depends on | — |
| Route | major |
| Spec | frontend-bridge (KDoc is in FIR/PSI; ADR-0001 internal API list), goast printer (comments), `const val` emission |

## Goal
Exported Go has `go doc` text, and constants stay recognisable.

## Scope
- in: (1) KDoc on top-level and member declarations (class, function, property, constructor, enum entry) → a Go doc comment on the generated declaration, in Go style (`// Name does ...` first sentence kept as written; `@param`/`@return` as plain lines; Markdown left as is). Also on export-to-Go output (ADR-0030). (2) `const val` and constant initializers: if FIR still holds the unevaluated initializer of a `const val` (check before building), print shifts, underscores and radix as written (`1 shl 10` → `1 << 10`, `0b1010`, `0x7f`, `1_000_000`); else record why not and skip (2).
- out: ordinary `//` comments inside bodies (no IR anchor; record a Q row).

## Acceptance criteria
- [ ] golden with KDoc on each declaration kind; `go doc` on the generated package shows it (a test or the export e2e case)
- [ ] golden for constants as written, or a completion note explaining why FIR does not keep them
- [ ] ADR-0001 internal-API table updated if a new FIR/PSI API is used
- [ ] Definition of Done (CLAUDE.md) satisfied, in particular item 3 (readable output) and 4 (`//line` mappings stay correct)

## Notes
Found by the DOC-05 pilot (comments not carried over, `KIB = 1L shl 10` printed as `1024`).

Golden `.go` files change wholesale: regenerate with `-PupdateGolden`, but every `.out` (program output) must stay byte-identical, which is the behaviour check. `gokt/` (generated launcher) is regenerated with `./gradlew launcherSync`; `launcherCheck` must pass. Report before/after counts of the targeted patterns and total generated lines.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result (incl. before/after counts of the patterns below over tests/golden and genki's gen/)
