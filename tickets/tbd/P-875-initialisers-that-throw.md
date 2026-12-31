# P-875 · Initialisers of companions and objects that throw or give `Unit`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.6 |
| Depends on | P-857 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
An initialiser runs when Kotlin runs it, or the program is refused.

## Scope
- in: `companion object { val z: Int = error("no") }` runs at program start, so that a `catch` at the first use never sees it
- in: `fun stop(): Nothing` as the initialiser of a companion or top-level property: internal error
- in: `object O { val b = println("x") }`: "type `Unit` has no Go type"
- in: `class C { val m = mutableListOf(object : R { .. }) }` is refused

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-857, P-862 and P-859 (2026-12-31), older than that work.
