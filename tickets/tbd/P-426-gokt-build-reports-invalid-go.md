# P-426 · `gokt build` reports generated Go that does not compile instead of exiting 0 (EV-011 follow-up)

| Field | Value |
|---|---|
| Stage / WP | post-0.15, findings of the eva-ui-task-manager demo (gogpu/ui) |
| Depends on | P-425 |
| Route | scout |
| Spec | docs/dialect.md; eva-ui-task-manager `docs/gokotlin-findings.md` |

## Goal
A compiler bug that emits invalid Go is reported by `gokt build` as an internal error (with the Go diagnostic and `.go:line`), not later by `go build`.

## Scope
- in: the construct below, its neighbours named in the acceptance criteria
- out: other findings of the same app (their own tickets P-425..P-434)

## Repro / context
EV-011 shows `gokt build` exiting 0 on Go that does not type-check. The goldens catch this for known shapes only. Options to weigh, with cost on goktmark and genki: `go/types` check of the generated packages inside `gokt` (the native launcher is Go, so it can type-check without a `go build`), `go vet` as now in the gate, or `go build -o /dev/null` of the generated packages. The check must not double a warm build's time.

Source: eva-ui-task-manager `docs/gokotlin-findings.md` (full text, diagnostic, workaround site `// EV-NNN`). Q rows: —.

## Acceptance criteria
- [ ] decision with measured cost (warm `gokt build` of goktmark and genki, before and after) in the completion note; an ADR if it changes the build contract
- [ ] a forced invalid output (test hook) is reported with exit 1 and names the compiler as the culprit (an internal error message that asks for a bug report)
- [ ] the eva workaround can be removed (say which `// EV-NNN` site; the sentinel updates the app)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification:
