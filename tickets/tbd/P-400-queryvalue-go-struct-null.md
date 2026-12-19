# P-400 · `queryValue<Time>` of a NULL column returns a nil non-null `Time` (Q980)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta: silently wrong) |
| Depends on | P-399 |
| Route | scout |
| Spec | `stdlib/ext/sql/Sql.kt` (`queryValue`, `queryValueOrNull`, KDoc lines ~131, ~155), ADR-0055 "Amended in P-399", Q708 |

## Goal
`queryValue<T>` for a Go struct `T` (e.g. `Time`) behaves as its KDoc says: a NULL is a scan error for non-null `T`, null for `queryValueOrNull<T>`; and it scans without the `**T` cost where that is safe (a fresh local).

## Scope
- in: `queryValue<Time>` / `queryValueOrNull<Time>` (and any other `gokotlin.sql` helper that scans into `ptr` of a Go struct); golden or e2e with a NULL and a non-NULL time column (the `sql_dsl` golden / e2e `sql_dsl` setup).
- out: `ptr` in user code (P-399, won't fix as a compiler change).

## Acceptance criteria
- [ ] NULL into `queryValue<Time>` is the documented error; `queryValueOrNull<Time>` gives null; non-NULL gives the time
- [ ] KDoc matches the behaviour; Definition of Done (CLAUDE.md)
