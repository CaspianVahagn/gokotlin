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
- [x] golden + run: a class implementing a Go interface with a `(X, error)`-like and a `(Model, Cmd)`-like method
- [x] the P-109 showcase has no `rt.Pair` in its `Update`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Q452. Also lets `fun f(): Pair<A, B>` exported to Go (S6) have a natural form; check ADR for S6 before deciding.

## Completion note
- Date: 2026-12-07
- Summary: `GoImplements.directMulti` (GoStubs.kt) marks a member of a final, non-generic class that implements a Go method with 2-3 results, no `error`, no value conversion, no `try`, no `@Throws`, not suspend, overriding no user member. Such a member is the Go method (`GoNames` gives it the Go name, `ClassCodegen.method` writes `GoInterfaces.directSignature` with the interface's named types, no wrapper). `IrToGo.multiReturn`: `return Pair(a, b)` and `return a to b` are `return a, b`, any other pair is unpacked through a temporary; `ExpressionToStatementLowering.returnInBranches` moves the `return` into the branches of a trailing `if` / `when` (`return a, b` per branch). Kotlin callers of the member get `rt.MakePair[A, B](x.Update(m))`.
- Deviations from ticket/spec (+ ADR link): a std interface with two non-error results exists after all (`fmt.State`): golden `go_multi_override`; a callable reference `obj::update` is the existing diagnostic (`unsupported: callable reference to update`), golden `go_multi_override_unsupported`. Members with an `error` result and open classes keep the wrapper (out of scope). The P-109 showcase does not exist yet; its `Update` with `return Pair(...)` / trailing `if` / `when` has no `rt.Pair`.
- Findings / open questions added to docs/open-questions.md: none; Q452 resolved.
- Verification: `check` + `e2eTest` BUILD SUCCESSFUL (324 golden, 9 export, 16 e2e passed); no golden changed; `gokt/` unchanged.
