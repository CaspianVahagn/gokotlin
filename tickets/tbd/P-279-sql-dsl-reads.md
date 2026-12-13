# P-279 · `gokotlin.sql` reads: queryAll, queryFirst(OrNull), forEachRow, isNoRows (spec 08 §1)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | P-271 |
| Route | scout |
| Spec | docs/spec/08-stdlib-dsls.md#1-databasesql--gokotlinsql |

## Goal
Query helpers over `database/sql` with explicit `scan(ptr(x))` row mapping and `defer rows.Close()`, as in §1.3.

## Scope
- in: `queryAll`, `queryFirst`, `queryFirstOrNull`, `forEachRow` on DB / Tx, ctx forms on DB / Tx / Conn, `isNoRows`; verify U1 (`throw errNoRows!!` keeps `errors.Is(err, sql.ErrNoRows)`, fallback in §0.9) and U3 (NULL into `Long?`) and U5 (P-248 tail shape)
- out: transaction (P-280), `queryValue<T>` (P-290), by-name column access (rejected)

## Acceptance criteria
- [ ] e2e `sql_dsl` on `modernc.org/sqlite` (as `gin_sqlite`), incl. NULL into `Long?`
- [ ] golden with the expected Go of §1.3 (`defer rows.Close()`, no `primary`/`addSuppressed` defer: see spec 08 'What changed vs. A', use a `finally { rows.closeResult() }`)
- [ ] docs page + `docs/dialect.md`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
No catch of `ErrNoRows` around the user's block (§7.3 #6).
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
