# P-886 · The companion of an enum class and of a value class starts at the first use

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.8 (proposed) |
| Depends on | P-884 |
| Route | major |
| Spec | docs/dialect.md (Enums, Value classes, Objects and companions), ADR-0017 |

## Goal
The `init` block and the initialisers of such a companion run when the JVM runs them, or the difference is in the docs and a warning tells the program.

## Scope
- in: silently wrong: `enum class E { A, B; companion object { init { println("E") } } }`, `println(E.A)` prints `A`; the JVM prints `E`, `A`. The block never runs when no member of the companion is used. The same for `E2.A.f()` with `val t = log("E2")` in the companion
- in: silently wrong: `@JvmInline value class V(val n: Int) { companion object { init { println("V") } } }`, `println(V(3).n)` prints `3`; the JVM prints `V`, `3`
- An entry is a number and a value class is its value: a check at every use is too much. Only a companion that runs code may cost anything (`companionRunsAtFirstUse`), and ordinary enums and value classes keep their Go

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`, or a warning and a line in `docs/dialect.md` and the won't-fix list
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-884 (2027-01-01), older than that work. Q89 (an enum's own `init` at program start) is another case, by design.
