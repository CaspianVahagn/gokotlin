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
