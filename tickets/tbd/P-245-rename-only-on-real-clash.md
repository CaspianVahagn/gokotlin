# P-245 · Rename a Kotlin name only on a real Go clash (not `bytes_` without an import of `bytes`, not a local named like its own package)

| Field | Value |
|---|---|
| Stage / WP | Readable Go output (owner request 2026-12-12, measured over 399 goldens / 74k lines and genki gen/ 259 files / 100k lines) |
| Depends on | — |
| Route | major |
| Spec | plan §3.2 naming, `GoNames.kt`, keyword escaping, import-name collision handling |

## Goal
A Kotlin identifier keeps its name in Go unless it really clashes with a Go keyword, a predeclared identifier that is used in that scope, or a package name imported by that file.

## Scope
- in: audit the reserved-name sets: a parameter or local is renamed for an imported package only when the file imports it (and ideally only when the scope uses it); the package's own name is never a clash; predeclared identifiers (`len`, `string`, `error`, ...) only when shadowing would break generated code in that scope.
- out: exported-name clashes between declarations (`_2`, unchanged).

## Acceptance criteria
- [ ] docs-pilot cases: parameter `bytes` with no `bytes` import keeps `bytes`; local `greeting` in package `greeting` keeps `greeting` (golden)
- [ ] count of identifiers ending in `_` in goldens/genki before/after; no golden `.out` change; `go vet` clean
- [ ] Definition of Done (CLAUDE.md) satisfied, in particular item 3 (readable output) and 4 (`//line` mappings stay correct)

## Notes
Found by the DOC-05 pilot.

Golden `.go` files change wholesale: regenerate with `-PupdateGolden`, but every `.out` (program output) must stay byte-identical, which is the behaviour check. `gokt/` (generated launcher) is regenerated with `./gradlew launcherSync`; `launcherCheck` must pass. Report before/after counts of the targeted patterns and total generated lines.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result (incl. before/after counts of the patterns below over tests/golden and genki's gen/)
