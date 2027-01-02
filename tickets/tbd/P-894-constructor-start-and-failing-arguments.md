# P-894 · A constructor call whose argument fails in a function of the program

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x (proposed) |
| Depends on | P-887 |
| Route | scout |
| Spec | docs/dialect.md (Objects and companions), ADR-0017 |

## Goal
A constructor call asks the closer question of P-887 whether the program can see its class start.

## Scope
- in: **silently wrong order**: `fun parse(s: String) = s.toInt()`, `class Own(val n: Int) { companion object { init { println("Own") } } }`, `try { Own(parse("x")) } catch (e: NumberFormatException) { println("nfe") }` prints `nfe`; the JVM prints `Own`, `nfe`. `startIsSeen` does not look into `parse` (`Own("x".toInt())` is right)
- in: starts that nobody needs: `Own(p.sum())` with a member that only computes, `Table(xs.size)` whose companion fills a list (golden `constructor_start_reads`, `tableClassInit.Run` in `Unseen`) lose the line
- in: the same for `this(..)` and `super(..)` (`ClassCodegen`, which asks after the lowerings)
- out: companion functions (P-887)

## Deliverables
- `startIsSeen` and `memberStartIsSeen` (`ConstructorStarts.kt`) are one function

## Acceptance criteria
- [ ] The program in a golden, compared with JVM Kotlin, normal and `--prod`
- [ ] The goldens that change lose a start that nobody can see, or were wrong
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-887 (2027-01-02), older than that work (since P-884). Tried there: of the 313 goldens on companions, constructors, headers and order only `constructor_start_reads` changed.
