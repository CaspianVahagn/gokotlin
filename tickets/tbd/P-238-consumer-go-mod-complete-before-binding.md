# P-238 · A consumer's first build: `go.mod` / `go.sum` completed for the libraries' Go modules **before** binding (GK-059, GK-080)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | P-179 |
| Route | major |
| Spec | ADR-0045 #5, `cli/.../Dependencies.kt` (`syncGoMod`, `completeGoMod`), `cli/.../Main.kt` `bindStubs` |

## Goal
`gokt build` of a fresh consumer of a gokotlin library (go.mod with only `rt`, no go.sum, empty module cache) succeeds on the first try.

## Scope
- in: `syncGoMod` today only runs `go mod edit -require=m@v` for the libraries' direct requirements (skipping their `// indirect` ones), and `completeGoMod` (P-179) runs only **after** a successful compile. So the binder loads packages from an incomplete graph: `missing go.sum entry ...` (empty cache, GK-080) or packages bound from the wrong versions (cascades like `Unresolved reference 'newStyle'`, `Return type mismatch ... Cmd?`). Fix: when `syncGoMod` changed `go.mod`, or `go.sum` lacks entries, complete the module graph and checksums before binding (e.g. `go mod download` of the added modules + `go list -mod=mod -deps` of the bound packages, or `go get m@v`); also add the library's new direct requirement's `go.sum` entry (GK-059 P5-02 note: robfig/cron). When completion fails (offline), stop with one line: `go.mod and go.sum are incomplete for the dependencies: run go mod tidy` instead of a Kotlin error cascade.
- out: `gokt add`; a GOPROXY-less mode beyond the one-line message.

## Acceptance criteria
- [ ] integration test (CLI test with a temp GOMODCACHE or the e2e `library_dependency` case): a consumer with only the `rt` requirement and no `go.sum` builds on the first `gokt build`, with a library that requires a module the consumer has never seen
- [ ] the offline case prints one line and no Kotlin diagnostics
- [ ] no extra `go` process on a warm build whose go.mod/go.sum are complete (measure: count of go invocations, like P-229)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Verified by reading the code (order of `syncGoMod` → bind → compile → `completeGoMod`); genki's builder container retries and copies go.sum as a workaround (GK-080).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
