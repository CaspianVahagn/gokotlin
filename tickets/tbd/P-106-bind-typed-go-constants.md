# P-106 · Bind numeric and named-type Go constants (`lipgloss.Left`, `time.Millisecond`)

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 spike (Q450); layout helpers of P-109 |
| Depends on | S5-04 (stubs) |
| Route | scout |
| Spec | ADR-0009 |

## Goal
Typed Go constants are visible in the stubs: `lipgloss.Left`, `Center`, `Right` (`Position`), `time.Millisecond` (`Duration`), `tea.ModCtrl`, so `joinVertical(Center, ...)` can be written.

## Scope
- in: `gokt-bind` emits constants of named numeric types (and untyped numeric ones) with their type; the stub declares `public external val left: Position` (a read of a Go constant, no copy), `const val` where the Kotlin type is a primitive; `Position` becomes constructible from the constant only (it stays opaque otherwise); a golden with `time.Millisecond * 5` and an e2e use of `lipgloss.JoinVertical(lipgloss.Center, ...)`
- out: iota groups as enums (a separate decision)

## Acceptance criteria
- [ ] golden: a typed constant of a local Go module is read from Kotlin and passed to a function of that type
- [ ] `joinVertical(center, a, b)` compiles in the P-102 spike project
- [ ] existing stub snapshots change only by the new constants; Definition of Done (CLAUDE.md) satisfied

## Re-evaluation on the huh path (P-102 rework, ADR-0040)
huh needs only `lipgloss.Position` for button alignment, which the DSL does not use. Standalone; layout helpers of P-109 need it.

## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
