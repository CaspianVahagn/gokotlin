# P-105 · `is` / `when` on a Go struct that an interface value holds by value (`tea.KeyPressMsg`), and a named empty interface as `Any`

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 spike (Q446, Q447); no longer blocks P-102a (huh path), dependency of P-109 |
| Depends on | S3-08 (casts, `is`), S5-07, S5-08 |
| Route | scout |
| Spec | ADR-0009, `docs/dialect.md` (type switches, calling Go) |

## Goal
`when (msg) { is KeyPressMsg -> ...; is TickMsg -> ... }` on a `tea.Msg` matches the values Bubble Tea sends, not a pointer type that never occurs, and a named empty interface (`type Msg = uv.Event`, `type Event any`) is usable like `Any`.

## Scope
- in: for a stub class that is a Go struct held by value in interfaces (value-receiver methods, `recv = "value"`; bind data tells `T` vs `*T` method sets), the type switch emits `case pkg.T:` and the smart-cast variable is the value (`rt.Ptr` only where a pointer is needed); `is` on such an `Any` / interface value outside `when` (`if (m is KeyPressMsg)`); a named empty interface is bound as `Any` (a Go class is assignable to it, a cast is not needed); a golden with a Go module whose interface holds struct values (`switch m := v.(type) { case Key: ... }`)
- out: a general redesign of pointer vs value for stub classes (ADR-0009)

## Acceptance criteria
- [ ] golden + run: a Go function sends a value struct through an `any` / named empty interface, Kotlin `when` matches it; today it silently matches nothing (Q446)
- [ ] the P-102 spike's `update` (`val any: Any = p0` workaround) is not needed; the model class compiles with `when (msg) { is KeyPressMsg -> }` directly
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Q446 is the silent-failure part: until fixed, the DSL's `TuiModel` base (P-109) dispatches through `Any` and the generated Go needs the value case, which P-109 cannot produce without this ticket.

## Re-evaluation on the huh path (P-102 rework, ADR-0040)
The huh path has no message type switch. **Kept as an important standalone ticket**: the silent wrong match (`case *T` where Go holds `T`) is a correctness bug for any Go code that type-switches on interface values, independent of Bubble Tea. Dependency of P-109.

## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
