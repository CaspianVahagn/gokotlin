# P-883 · `mapOf(p)` with a `Pair` value

| Field | Value |
|---|---|
| Stage / WP | S9, 0.23.0 (proposed) |
| Depends on | P-871 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`val p = "a" to 1; mapOf(p, "b" to 2)` compiles. Today only `a to b` written in the literal is read as an entry, and a `Pair` value is refused (P-262).

## Scope
- in: `mapOf`, `mutableMapOf`, `hashMapOf`, `linkedMapOf` with an element that is a `Pair` value (a variable, a call, `if`), alone and next to `a to b`
- in: the lowering `SpreadLiterals` (P-871) writes `mapOf(*pairs)` as a loop over the pairs; a `Pair` value needs no more than the same path, without an array for a single one
- out: the Go of literals with `a to b` only, which stays as it is

## Acceptance criteria
- [ ] Golden `mapof_pair_value_unsupported` becomes a case that runs, compared with JVM Kotlin, normal and `--prod`; evaluation order of keys, values and pairs printed
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-871 (2027-01-01).
