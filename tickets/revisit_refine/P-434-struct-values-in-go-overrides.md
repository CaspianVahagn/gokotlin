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

## Closed: won't fix (owner, 2026-12-21)

Implemented by a major agent and measured, not merged. With `testing.AllocsPerRun`, Go calls of `Layout` had 0 allocations before and after for read-only, mutating, fresh-result and held-result bodies (Go already removes both boxes when the twin inlines). A non-inlinable body went from 1 to 0, and a `try`/catch body stayed at 1. The member's form has to be chosen from the signature, because callers in other packages and library headers cannot see the body. So the change would have made a Kotlin call of such a member on the class copy its structs, while every other Kotlin function shares them. That cost outweighed one allocation in rare cases. The full patch (ADR-0059 draft, goldens `go_iface_struct_values*`, e2e `go_value_overrides` with the allocation test) is kept outside the repo in `../p434-struct-values-not-merged.patch`. Reopen when a profile shows the allocation. See CHANGELOG Won't fix (Q1091).
