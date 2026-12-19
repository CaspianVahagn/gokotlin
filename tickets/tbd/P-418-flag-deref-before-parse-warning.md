# P-418 · Warning: `!!` of a `flag.*` pointer before `flag.parse()` (Q775)

| Field | Value |
|---|---|
| Stage / WP | open-questions decisions (owner 2026-12-19) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (Go pointers, flag); P-407 `SingleStatementTransactions` and P-293 `KeyValuePairs` (pre-lowering IR checks) |

## Goal
`val n = flag.int("n", 0, "")!!` followed by `flag.parse()` in the same function gets a warning at the `!!`: the value is read before parsing, so the parsed value is silently lost (the same trap as Go's `*flag.Int`).

## Scope
- in: an IR check before lowering (pattern of `SingleStatementTransactions`): in one function body, a `!!` (or any dereference: `.value`, a use as non-null) of the result of a `go.flag` pointer-returning function (`int`, `int64`, `string`, `bool`, `duration`, `float64`, `uint`, ... and the `FlagSet` members) that runs before a later `flag.parse()` / `FlagSet.parse(...)` call of the same set in the same body, straight-line order only. Message: `this reads the flag before flag.parse(): keep the Int? and apply !! after parse()`.
- out: flow across functions, branches and loops (no warning when unsure); `flag.intVar` (writes through a pointer, fine).

## Acceptance criteria
- [ ] golden `flag_deref_before_parse` with `.warn`: warned (top-level `flag.int(..)!!` then `parse()`, a `FlagSet`), not warned (`!!` after `parse()`, kept `Int?`, `intVar`, `parse()` in another function, branches)
- [ ] dialect.md flag note + docs site; Q775 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
