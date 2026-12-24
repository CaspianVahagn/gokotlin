# P-482 · **Silently wrong.** An integer division by zero fails after the later calls of the argument list

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; owner rule 2026-12-24: fixed before 0.19.0-alpha) |
| Depends on | P-476 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
An operand that can fail does so before the later operands run.

## Evidence (reproduced with 0.18.0-alpha)
Q1191: `f(5 / p, e())` with `p == 0` runs `e()` first, then throws; Kotlin throws first. P-476 has the rule (`Effects.mustPrecede`, FAILS before RUNS) but Go moves the division behind the call.

## Scope
- in: `/` and `%` of integers whose divisor is no constant other than 0; every other operand that can fail without a call in Go: an element read `xs[i]`, a map read with `!!`, a nil dereference, a checked cast, `lateinit`
- in: no temporary where the failure cannot be observed (nothing after it runs code), none for constant divisors: count the temporaries in the five projects

## Acceptance criteria
- [ ] every case above is a golden (or a row of one) with the output of JVM Kotlin; variants of the same shape probed, new failures fixed here or reported as a finding
- [ ] no Go that does not type-check and no silent difference is left for these shapes; what stays unsupported is a diagnostic with a position
- [ ] the Q rows are closed, `docs/dialect.md` and `CHANGELOG.md` updated
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
