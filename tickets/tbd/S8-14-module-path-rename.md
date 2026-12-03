# S8-14 · Rename the Go module path to `github.com/caspian/gokotlin`

| Field | Value |
|---|---|
| Stage / WP | S8 (plan), v0.2 tooling; from S8-05 (ADR-0022) |
| Depends on | S8-05 |
| Route | drone |
| Spec | docs/adr/0022-v02-tooling-scope-and-identifiers.md; docs/spec/00-decisions.md T8 |

## Goal
The placeholder `github.com/gokotlin/gokotlin` is gone everywhere. The modules are `github.com/caspian/gokotlin/rt` and `github.com/caspian/gokotlin/bind`.

## Scope
- in: `rt/go.mod`, `bind/go.mod`, `go.work`; Go imports inside `rt` and `bind`; the rt import path the compiler emits (stdlib `@GoIntrinsic` templates, the backend constant, `gokt build`'s `go.mod` writing); e2e `go.mod` files; unit tests; all golden `.go` files (`-PupdateGolden`, then check that only the import path changed); docs (README, docs/*.md)
- in: the Gradle/IntelliJ plugin IDs and the Maven group where they already exist in build files (`io.github.caspian.gokotlin`, group `io.github.caspian`)
- out: publishing (S8-10), the Woodpecker pipeline (P-05)

## Acceptance criteria
- [ ] `grep -rn "gokotlin/gokotlin" --exclude-dir=build --exclude-dir=.git .` finds only history (ticket completion notes, ADR-0022)
- [ ] the full gate is green; the changes in the golden `.go` files are import lines only
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
