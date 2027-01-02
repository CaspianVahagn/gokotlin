# P-892 · The companion of an interface starts with the first object of a class that implements it

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x (proposed) |
| Depends on | P-880, P-887 |
| Route | major |
| Spec | docs/dialect.md (Objects and companions), ADR-0017 |

## Goal
The companion of an interface with a default method starts when the JVM starts it, or the difference is in the docs and the won't-fix list.

## Scope
- in: **silently wrong order**: `interface I { fun d() = 1; companion object { init { println("I") } } }`, `class C : I`, `C()` prints `I` on the JVM (a class starts the interfaces that declare a default method, before itself); gokt prints it at the first use of a member of the companion, or never
- in: an interface without a default method starts at the first use of its companion on the JVM too, as here (probed): that must stay
- in: the order between the superclass, the interfaces and the class, several interfaces, an interface that extends one, an `object` and an enum that implement it, another package and library
- out: calls of a companion function (P-887)

## Deliverables
- the rule in `startedSuperclass` / `startedCompanion` (`Evaluation.kt`), which every place that starts a class asks, or the lines in the docs

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`, or a line in `docs/dialect.md` and the won't-fix list
- [ ] A class whose interfaces have no companion that runs code keeps its Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-887 (2027-01-02), older than that work (0.22.8-alpha too). P-880 left interfaces out.
- `isStarted` (`Evaluation.kt`) says that code of a class has not started its interfaces; that changes with this ticket.
