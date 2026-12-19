# P-388 · `e.err == eof` of a caught `GoError` is never true (Q776, silently wrong)

| Field | Value |
|---|---|
| Stage / WP | pre-beta bug fix (owner 2026-12-19: fix before beta) |
| Depends on | — |
| Route | major (equality codegen of Go errors, rt) |
| Spec | Q776 in `docs/open-questions.md`; ADR on Go errors / `GoError` (grep `docs/adr` for GoError, `rt.WrapError`); `docs/dialect.md` "Errors" |

## Goal
`catch (e: GoError) { if (e.err == eof) ... }` is true when the Go error is `io.EOF`, as Kotlin's `==` on the same Go error value reads.

## Scope
- in: `==` / `!=` / `equals` between Go error values and between a Go error and a Go error sentinel (`io.EOF`, `go.os.errNotExist`, ...), the generated `rt.Equals(e.Err(), rt.WrapError(io.EOF))` compares the raw error with a wrapped one. Find every place an operand is wrapped on one side only (the Kotlin type of `e.err` vs the type of the stub constant), make both sides the same representation, or compare Go errors by Go `==` (identity, as Go code does; `errors.Is` stays the explicit `` `is`(e, eof) ``). Also `when (e.err) { eof -> }`.
- out: `errors.Is` semantics for `==` (Go code uses `==` for sentinels, so `==` stays identity).

## Acceptance criteria
- [ ] golden `go_error_sentinel_equality` (`.kt`, `.go`, `.out`): `e.err == eof` true for `io.EOF`, false for another error, `!=`, `when` subject, a sentinel from another package, a nullable `GoError?`
- [ ] Q776 moved to `docs/close_questions.md`, CHANGELOG `### Fixed`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in gokt-1brc. Workaround today: `` `is`(e, eof) ``.
