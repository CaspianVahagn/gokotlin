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
- [ ] `newStyle().foreground(c).bold(true)` generates `lipgloss.NewStyle().Foreground(c).Bold(true)`
- [ ] no behaviour change in the existing goldens (bytes only where the chain shortens)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Q451: `rt.Ptr(rt.Ptr(rt.Ptr(lipgloss.NewStyle()).Foreground(...)).Bold(true))`.

## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
