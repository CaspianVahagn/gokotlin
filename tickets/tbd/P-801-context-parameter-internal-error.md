# P-801 · A context parameter ends in an internal error instead of a diagnostic

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | scout |
| Spec | docs/dialect.md (context parameters) |

## Goal
`context(l: Log) fun work()` is reported as unsupported at its line, as `docs/dialect.md` says, or it works.

## Scope
- in: `class Log { fun add(s: String) = println(s) }`, `context(l: Log) fun work() { l.add("x") }`, `with(Log()) { work() }` gives `internal error: ... undefined: l` (0.21.0-alpha and 2.5.0 alike)
- in: functions, properties, members, function types with a context; a lambda of such a type
- out: support, unless it turns out to be the smaller change: a context parameter is an ordinary first parameter in Go. Say so in the note, the owner decides

## Deliverables
- diagnostic at `.kt:line:col` with a way out (pass it as a parameter), golden of the diagnostics

## Acceptance criteria
- [ ] No form of a context parameter reaches an internal error
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the Kotlin 2.5 spike of P-514 (2026-12-28).

## Completion note
