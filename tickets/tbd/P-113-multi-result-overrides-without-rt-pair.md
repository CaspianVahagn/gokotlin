# P-113 · Optimisation: `Pair`-returning overrides of Go interface methods without `rt.Pair` (`Update(msg) (Model, Cmd)`)

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 spike (Q452); optimisation |
| Depends on | S5-08 |
| Route | scout |
| Spec | ADR-0009 |

## Goal
A Kotlin method that implements a Go method with two results is `func (a *App) Update(msg tea.Msg) (tea.Model, tea.Cmd) { ... return a, cmd }`.

## Scope
- in: a method whose Kotlin return type is `Pair`/`Triple` and which implements a Go interface method with that many results is emitted with multiple results directly; `return Pair(a, b)` is `return a, b`; no private `update` + exported wrapper + `rt.WidenPair`; golden
- out: Kotlin methods that are not overrides

## Acceptance criteria
- [ ] golden + run: a class implementing a Go interface with a `(X, error)`-like and a `(Model, Cmd)`-like method
- [ ] the P-109 showcase has no `rt.Pair` in its `Update`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Q452. Also lets `fun f(): Pair<A, B>` exported to Go (S6) have a natural form; check ADR for S6 before deciding.

## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
