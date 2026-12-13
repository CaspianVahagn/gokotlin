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
- [x] e2e `sql_dsl` on `modernc.org/sqlite` (as `gin_sqlite`), incl. NULL into `Long?`
- [x] golden with the expected Go of §1.3 (`defer rows.Close()`, no `primary`/`addSuppressed` defer: see spec 08 'What changed vs. A', use a `finally { rows.closeResult() }`)
- [x] docs page + `docs/dialect.md` (dialect.md done; docs-site page left to the sentinel)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
No catch of `ErrNoRows` around the user's block (§7.3 #6).
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note (2026-12-13)
- `stdlib/ext/sql/Sql.kt` (header `database/sql context errors`): `queryAll`, `queryFirst`, `queryFirstOrNull`, `forEachRow` on `DB`, `Tx` and (ctx forms) `Conn`, plus `GoError.isNoRows`. Bodies are `return try { ... } finally { rows.closeResult() }` so a call that ends the function is the P-248 `defer` shape (U5); `queryFirst` throws `errNoRows!!` inside the `try`, no `catch` of `ErrNoRows`.
- U1, U3, U5 verified (Q685). Cleanup form and vararg noise: Q686, Q687 (X8 / P-291). No docs-site page created (owner/sentinel step).
- Tests: golden `sql_dsl` (compile-and-shape, no driver), e2e `sql_dsl` on `modernc.org/sqlite` (NULL into `Long?`, `isNoRows`, ctx forms, Tx, Conn).
- Docs: `docs/dialect.md` section "Database reads: gokotlin.sql".
- Verification: `goldenTest -Pcase=sql_dsl`, `e2eTest -Pcase=sql_dsl`, `e2eTest -Pcase=gin_sqlite`, `:stdlib:checkStdlibExt`, `goldenTest -Pcase=json_dsl`, `-Pcase=httptest_dsl` all pass.
