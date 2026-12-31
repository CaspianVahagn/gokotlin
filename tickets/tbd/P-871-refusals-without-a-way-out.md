# P-871 · Refusals with a wrong reason or without a way out

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.6 (proposed) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Each program compiles, or gets one message with the actual reason and a way out.

## Scope
- in: `value class L(val v: List<Int>?)` with `setOf(L(null))`: "declares its own equals / hashCode", which it does not
- in: `value class F(val v: (Int) -> Int)`: "`Function1.hashCode()` has no Go mapping" and a message about a comparison that the program does not make
- in: `companion object { val lz by lazy { Pt(1, "a") } }` with a value class of several properties: "delegated property lz" and "function <get-lz> has no Go name"
- in: `mutableSetOf(*arr)`: no spread in a collection literal
- in: `sortedBy { TODO() }`: "Overload resolution ambiguity" does not name `sortedBy<T, Int> { .. }`

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-864, P-865 and P-860 (2026-12-31), older than that work.
