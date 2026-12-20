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

## Completion note
- Date: 2026-12-20
- Summary: `compiler/backend/.../FlagDerefBeforeParse.kt` (pre-lowering IR check, registered in `Driver.kt` after `SingleStatementTransactions`): in one function body (block body; a lambda body is its own), a `val` whose initializer is `!!` of a call of a pointer-returning `flag` function (identified by the Go stub: package `flag`, name `Int`/`Int64`/`Uint`/`Uint64`/`String`/`Bool`/`Float64`/`Duration`, nullable result; package functions or `FlagSet` members on a local), or `!!` of a local `val` that holds such a pointer, followed by a top-level statement `Parse` of the same set (package `parse()`, or `fs.parse(args)` on the same local), is reported at the `!!`. Branches, loops, lambdas, other functions and other sets: no warning. `intVar` returns nothing and never matches.
- Deviations from ticket/spec (+ ADR link): none. `flag.func` and `TextVar`-style registrations return no pointer and are not covered. No unit test beyond the golden (the check has no pure helper to test).
- Findings / open questions added to docs/open-questions.md: none. Q775 moved to close_questions.md.
- Verification: `./gradlew goldenTest -Pcase=flag_deref_before_parse` -> pass (4 warnings: `!!` then `parse()`, two in one body, via a local `val p`, a `FlagSet`; not warned: `!!` after parse, kept `Int?`, `intVar`, no parse, in a branch, another set, parse in another function); `-Pcase=sql_transaction_single_statement`, `go_address_of_var`, `go_address_of_val`, `go_func_type_error_result` -> pass. No `go.flag` use in `launcher/`, `tests/e2e`, `stdlib/`.
