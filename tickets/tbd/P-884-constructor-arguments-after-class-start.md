# P-884 · A class starts before the arguments of its constructor

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-880 |
| Route | major |
| Spec | docs/dialect.md (Objects and companions, Evaluation order), ADR-0017 |

## Goal
`Own(f())` starts the companion of `Own`, then calls `f`, as the JVM does (`new` starts the class before the arguments are evaluated).

## Scope
- in: silently wrong order: `class Own(val n: Int) { companion object { init { println("own") } } }`, `Own(log("arg"))` prints `arg`, `own`; the JVM prints `own`, `arg`. The same for `constructor() : this(log("arg"))`. The start is in the Go constructor, which runs after its arguments
- in: silently wrong value: `show(counter, Own(1).n)` with an `init { counter++ }` in the companion reads `counter` after the companion has run (`1 1`, the JVM `0 1`). `CalleeEffects.compute` does not count what a constructor starts
- in: the same through a superclass (P-880)
- out: arguments without an effect, and classes without a lazy companion: their Go stays as it is

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [ ] A constructor call whose arguments have no effect keeps its Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-880 (2027-01-01), older than that work.
