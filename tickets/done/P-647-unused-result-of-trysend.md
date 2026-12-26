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
- [x] Golden: both as a statement, in a loop, as the last expression of a `Unit` lambda, with an argument that has an effect; for `Chan<Int>`, a class and `T`; normal and `--prod`
- [x] other expressions that become a statement with a result variable are checked for the same fault
- [x] the workarounds PH-035 in gokt-physics can go (tried in a copy)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: `DroppedValues` follows an unused value through blocks, inlined functions, `if` / `when`, `try` and `!`; `SelectValueLowering` uses it for every valued `select`, `DroppedReceiveLowering` turns an unused `tryReceive()` into `gokotlin.internal.dropReceive`. Golden `chan_try_unused`. Other statements with a result (inline functions with early returns or a result variable, `when`, `try`, elvis, safe calls, `firstOrNull`) were probed and compile. The PH-035 workarounds of gokt-physics were replaced by `trySend` / `tryReceive` in a copy: it builds, `go vet` is clean.
- Deviations from ticket/spec: none
- Findings / open questions added: P-650, P-651
- Verification: goldens `chan_try_unused` and every `select` case, normal and --prod probes.
