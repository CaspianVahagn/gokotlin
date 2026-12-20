# P-434 · Go struct parameters and results stay values in overrides of Go interface methods (EV-013)

| Field | Value |
|---|---|
| Stage / WP | post-0.15, findings of the eva-ui-task-manager demo (gogpu/ui) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md; eva-ui-task-manager `docs/gokotlin-findings.md` |

## Goal
An override of a Go interface method with struct-value parameters or results (`Layout(ctx, constraints geometry.Constraints) geometry.Size`) is generated without `rt.Ptr` round trips when the Kotlin body does not need a reference.

## Scope
- in: the construct below, its neighbours named in the acceptance criteria
- out: other findings of the same app (their own tickets P-425..P-434)

## Repro / context
Today:
```go
func (hh *HudHost) Layout(ctx widget.Context, constraints geometry.Constraints) geometry.Size {
    return *hh.Layout_(ctx, rt.Ptr(constraints))
}
```
two allocations per call on a per-frame hot path (gogpu/ui widgets). Related: ADR-0055 value classes, P-310 pointer decisions.

Source: eva-ui-task-manager `docs/gokotlin-findings.md` (full text, diagnostic, workaround site `// EV-NNN`). Q rows: Q1091.

## Acceptance criteria
- [ ] golden with a Go interface whose method takes and returns structs by value; allocation count measured (`testing.AllocsPerRun` in an interop test) before and after
- [ ] no change where the body keeps or mutates the reference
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
