# P-667 · `val a = ::top; a == null` is Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S1, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
A comparison of a non-null function value with `null` compiles.

## Evidence
Found by P-663, 2026-12-26; the same in 0.20.0-alpha. `fun top(x: Int) = x; fun main() { val a = ::top; println(a == null) }` is `declared and not used: a`: the answer `false` is written without the read of `a`, and the variable is not marked as unread. The same with an instance of a class compiles.

## Acceptance criteria
- [ ] Golden: `==` / `!=` with `null` of a `val` that holds a reference, a lambda and a bound reference, as the only use of the `val`
- [ ] Definition of Done (CLAUDE.md) satisfied
