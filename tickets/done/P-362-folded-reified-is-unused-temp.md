# P-362 · A reified `x is T` folded to a constant leaves an unused temporary (Go does not compile) (Q862)

| Field | Value |
|---|---|
| Stage / WP | follow-up of P-361 |
| Depends on | — |
| Route | drone (lowering / dead temporary) |
| Spec | CLAUDE.md DoD 3 (no dead code from lowerings) |

## Goal
`inline fun <reified T> isA(x: Any) = x is T; isA<Real>(Fake())` compiles: when the type test folds to a constant, the argument is still evaluated once for its effects but no unused `_t1 :=` is left (`_ = f()` or the bare call).

## Acceptance criteria
- [ ] golden `reified_is_folded`: folded true and false cases with an effectful argument (evaluated once) and a pure one; `go vet` clean
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-17)
- Summary: the inlined argument's temporary (`IR_TEMPORARY_VARIABLE`) whose only read a folded `is` took (`readsOf` skips a folded read, `foldedValues`) has no Go local any more: `declare` emits its initializer through `discarded` (a call as a bare statement, `NewFake()`; a pure value dropped, and the locals it reads get `_ = x` through `lostReads`), once. A temp that is read anywhere else keeps its declaration as before, and so does a type switch subject (its cases are not folded in the emitted Go, `readVisitor` counts them as before).
- Deviations: none from the brief's fix (layer: `IrToGo.kt` readsOf / declaration, no lowering change). The golden argument is `Holder(Fake()).fake` for the pure case (`h.fake`), not a local `val`, since a local argument is read directly and its `_ = pure` is the existing user-local rule.
- Findings: none new (Q862 closed).
- Goldens: new `reified_is_folded` (`isA<Real>(effect("a"))` folded false, `isA<Fake>(effect("b"))` folded true, both printing once; `isA<Real>(h.fake)` pure; `isA<Real>(Fake())`). The full run first failed `template_var_switch_edges` (`undefined: _t3`: the type switch subject, fixed by the `switches` exclusion). No existing `.go` or `.out` changed.
- Verification: `goldenTest -Pcase=reified_is_folded -PupdateGolden` then PASS; `goldenTest -Pcase=template_var_switch_edges` PASS; `:compiler:backend:test` PASS (29 tests, 0 failures); full `goldenTest` (no update) 606 passed, 0 failed.
