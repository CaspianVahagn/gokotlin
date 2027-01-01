# P-887 · A member of a companion starts the class before its arguments

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x (proposed) |
| Depends on | P-884, P-886 |
| Route | major |
| Spec | docs/dialect.md (Objects and companions), ADR-0017 |

## Goal
A call of a companion function, and a write to a companion property, starts the class before its arguments are evaluated, as on the JVM.

## Scope
- in: **silently wrong order**, ordinary classes: `class E { companion object { init { println("START E") }; fun g(n: Int) = n } }` with `println(E.g(log("a")))` prints `a`, `START E`; the JVM prints `START E`, `a`. The same for `E.v = log("a")`
- in: `K.g(E.A)` with `class K { companion object { init { println("START K") }; fun g(e: E) = e.ordinal } }` and an enum `E` with a companion that prints: the JVM starts `K`, then `E`; gokt `E`, then `K`
- out: enum classes and value classes (P-886 has the order right: `EntryStarts.receiver` puts the trigger in front), constructor calls (P-884)

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`; a call whose arguments have no effect keeps its Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-886 (2027-01-01), older than that work (0.22.7-alpha too). The Go function of the member starts the class, after the arguments.
- An `object` has the right order already (`O.g(log("a"))`, probed): its accessor is the receiver.
