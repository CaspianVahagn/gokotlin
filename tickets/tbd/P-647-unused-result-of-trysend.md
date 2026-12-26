# P-647 · `ch.trySend(v)` and `ch.tryReceive()` as a statement: Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S7 (channels), after 0.20.0-alpha |
| Depends on | P-541 |
| Route | scout |
| Spec | docs/dialect.md (P-541) |

## Goal
A call of `trySend` or `tryReceive` whose result is not used is a `select` with an empty `default` and no variable.

## Evidence
gokt-physics PH-035, 2026-12-26, 0.20.0-alpha: `for (h in hits) ch.trySend(h)` and `ch.tryReceive()` give `internal error: ... declared and not used: _t2`. `receiveOk()` and `select<Int> { }` as statements are right.

## Acceptance criteria
- [ ] Golden: both as a statement, in a loop, as the last expression of a `Unit` lambda, with an argument that has an effect; for `Chan<Int>`, a class and `T`; normal and `--prod`
- [ ] other expressions that become a statement with a result variable are checked for the same fault
- [ ] the workarounds PH-035 in gokt-physics can go (tried in a copy)
- [ ] Definition of Done (CLAUDE.md) satisfied
