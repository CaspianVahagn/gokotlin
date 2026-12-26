# P-645 · Small findings of ray-trace and 3d-transform

| Field | Value |
|---|---|
| Stage / WP | S6 / S8, after 0.20.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
The generated Go of the two math showcases has no needless temporaries and the messages point to the cause.

## Evidence
GG-004 to GG-013, GG-017 and GG-018, each with its smallest example, in `~/development/gokotlin/gokt-gg/ray-trace/docs/gokotlin-findings.md` and `~/development/gokotlin/gokt-gg/3d-transform/docs/gokotlin-findings.md`: init check at every read of a companion `val`; `find(x)?.t ?: d` through a pointer; `h := _t1` after `?: continue`; constant indices of `g[0, 1] += x` in temporaries; receiver `v_`; names of non-ASCII functions; `const val` with a non-ASCII name read as a number (`ConstReferences.kt`); `(math.Pi)`; a misleading hint for a missing import of an own `times`; `flatMap` inside `mapOf` through a pointer to a slice; library functions differ from the JVM in the last digit (docs).

## Scope
- in: triage each one, fix or close as by design in `CHANGELOG.md`
- out: GG-016 (a fault of gg), GG-001 (Q1360)

## Acceptance criteria
- [ ] every finding has a decision; goldens for what changed
- [ ] Definition of Done (CLAUDE.md) satisfied
