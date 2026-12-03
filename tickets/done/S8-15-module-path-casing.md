# S8-15 · Correct the identifiers to the real account `CaspianVahagn`

| Field | Value |
|---|---|
| Stage / WP | S8 (plan), v0.2 tooling; follow-up of S8-14 (ADR-0022 amendment) |
| Depends on | S8-14 |
| Route | drone |
| Spec | docs/adr/0022-v02-tooling-scope-and-identifiers.md (Amendment 2026-12-03); docs/spec/00-decisions.md T8 T22 T23 |

## Goal
The repository is https://github.com/CaspianVahagn/gokotlin. Every `github.com/caspian/gokotlin` becomes `github.com/CaspianVahagn/gokotlin` (exact casing), and every `io.github.caspian` group or plugin ID becomes `io.github.caspianvahagn`.

## Scope
- in: everything S8-14 touched (rt/bind `go.mod` and Go sources, stdlib templates, compiler, cli, tests incl. all golden `.go`, e2e `go.mod`, docs, README), the IntelliJ `plugin.xml` `<id>`, `intellij-plugin/build.gradle.kts` `group`
- out: history (ticket Completion notes in `tickets/done/`, ADR-0022's own text)

## Acceptance criteria
- [ ] `grep -rn "caspian/gokotlin\|io\.github\.caspian\b" --exclude-dir=build --exclude-dir=.git --exclude-dir=.gradle .` finds only history; mixed case is kept exactly (`CaspianVahagn`)
- [ ] golden `.go` changes are import paths only; full gate green; `rt` and `bind` vet/test green
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-03
- Summary: Replaced `github.com/caspian/gokotlin` with `github.com/CaspianVahagn/gokotlin` and `io.github.caspian` (group, plugin id) with `io.github.caspianvahagn` in 232 files (the S8-14 file set: go.mod, Go sources, stdlib templates, compiler, cli, tests incl. 210 golden/debug `.go` files regenerated with `-PupdateGolden`, docs, README, `tickets/README.md`, `docs/open-questions.md`, `docs/handoff/2026-12-02-tooling-and-debugging.md`, IntelliJ `plugin.xml` and `build.gradle.kts`). Golden diff is import lines only. History files (`tickets/done/`, ADR-0022, `docs/spec/00-decisions.md`) untouched.
- Deviations from ticket/spec (+ ADR link): none. Filter step in the brief needed a fix: `grep -r .` output has no `./` prefix, so the anchored exclusions did not match; exclusions were rerun unanchored before sed. Import-order moves from gofmt are not separately counted (golden diff is 210 `-` / 210 `+` import lines).
- Findings / open questions added to docs/open-questions.md: none
- Verification: `mise exec -- ./gradlew check :cli:test e2eTest` -> BUILD SUCCESSFUL (210 golden/debug cases, 5 e2e/cli passed); `(cd rt && gofmt -l . && go vet ./... && go test ./...)` -> pass; `(cd bind && gofmt -l . && go vet ./... && go test ./...)` -> pass; residual grep for `github.com/caspian/` and `io.github.caspian` lists only `tickets/done/S8-05`, `tickets/done/S8-14`, `tickets/tbd/S8-15` (history); `git diff --stat` on ADR-0022, `00-decisions.md`, `tickets/done` -> empty.
