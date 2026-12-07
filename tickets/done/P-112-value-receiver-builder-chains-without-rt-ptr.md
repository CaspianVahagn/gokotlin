# P-112 · Optimisation: value-receiver builder chains without `rt.Ptr` copies (`lipgloss.NewStyle().Foreground(c).Bold(true)`)

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 spike (Q451); optimisation |
| Depends on | S5-07 |
| Route | scout |
| Spec | ADR-0009 |

## Goal
The generated Go of a Lip Gloss style chain is what a Charm user writes.

## Scope
- in: a call on a temporary whose Go receiver is a value (`recv = "value"`) is emitted without `rt.Ptr(...)` around the receiver when the temporary is a call result; the heap copy stays only where an address is needed; golden `lipgloss`-like local module
- out: pointer-vs-value of stub classes in general (ADR-0009)

## Acceptance criteria
- [x] `newStyle().foreground(c).bold(true)` generates `lipgloss.NewStyle().Foreground(c).Bold(true)`
- [x] no behaviour change in the existing goldens (bytes only where the chain shortens)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Q451: `rt.Ptr(rt.Ptr(rt.Ptr(lipgloss.NewStyle()).Foreground(...)).Bold(true))`.

## Completion note
- Date: 2026-12-07
- Summary: `GoCalls.call` calls a value-receiver method (`stub.recv == "value"`) on the unboxed receiver (`unboxed`: `rt.Ptr(f())` becomes `f()`), so a chain is boxed once at its end. Go copies a value receiver either way, so semantics are unchanged (tested: the style a chain starts from keeps its value). Field reads and pointer-receiver methods are untouched. Goldens re-blessed: `concurrent_context` (`rt.Ptr(time.Now().Add(...))`), `go_deref` (`r.Size().String()`); new golden `go_value_chain` (time.Time chain), `go_fluent_builders` extended with a lipgloss-shaped `Style`. The generated Go of the launcher (`gokt/`) changed through `launcherSync`: `gokt/tui/Theme.go`, `gokt/tui/Tui.go`, `gokt/GradleTasks.go` lose their `rt.Ptr` nests.
- Deviations from ticket/spec (+ ADR link): none. Docs site not changed (output polish only); `docs/dialect.md` has the bullet.
- Findings / open questions added to docs/open-questions.md: none; Q451 resolved (the fields-of-call-result case `rt.Ptr(t.Field(16)).Tag` stays).
- Verification: `check` + `e2eTest` BUILD SUCCESSFUL (322 golden, 9 export, 16 e2e passed).
