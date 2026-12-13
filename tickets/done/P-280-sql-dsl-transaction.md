# P-280 · `gokotlin.sql` `transaction { }` on DB, ctx form with TxOptions on DB and Conn (spec 08 §1)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | P-278, P-279 |
| Route | scout |
| Spec | docs/spec/08-stdlib-dsls.md#1-databasesql--gokotlinsql |

## Goal
A block-scoped transaction that commits on normal exit and rolls back on any exception or non-local return.

## Scope
- in: `db.transaction { tx -> }`, `transaction(ctx, TxOptions?)` on DB and Conn; Go: `defer tx.Rollback()` right after Begin, Commit at the end, no `done` flag (§7.3 #4); explicit ctx (ADR-0039 decision 4)
- out: an `Isolation` enum (rejected)

## Acceptance criteria
- [x] e2e `sql_dsl`: commit, rollback on exception, rollback on `return` out of the block
- [x] golden with the expected Go
- [x] docs page section (dialect.md done; docs-site page left to the sentinel)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Rollback after Commit returns `ErrTxDone`, which is dropped (release-only cleanup, §7.3 #3).
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note (2026-12-13)
- `stdlib/ext/sql/Sql.kt`: `DB.transaction(block)`, `DB.transaction(ctx, block)`, `DB.transaction(ctx, opts, block)`, `Conn.transaction(ctx, block)`, `Conn.transaction(ctx, opts, block)`. Body: `val tx = begin()/beginTx(ctx, opts)`, `return try { val result = tx.block(); tx.commit(); result } finally { tx.rollbackResult() }`; no `done` flag, the rollback error is dropped (`rollbackResult()`), no nested recover closure. A transaction that ends the function gives the P-248 `defer`; elsewhere a func literal.
- Deviation: the ctx form is two overloads (with and without `opts`) instead of `opts = null` (Q700, no default-argument temporary).
- Findings: Q698 (`Unit` block with a non-local `return` fails to compile), Q699 (readable Go: `rt.ResultErr`, `rt.NonNil`), Q700.
- Tests: e2e `sql_dsl` (commit tail and mid-function, rollback on an exception, on a failing statement, on a non-local `return`, a cancelled ctx with options, commit and rollback of the ctx form on DB and on Conn, DB content printed after each), golden `sql_dsl` (`Transfer` tail, `Reset` mid-function with options, `OnConn`).
- Docs: `docs/dialect.md` "Database reads" (transactions part); the docs-site page is left to the sentinel.
- Verification: `e2eTest -Pcase=sql_dsl`, `goldenTest -Pcase=sql_dsl`, `:stdlib:checkStdlibExt`, `e2eTest -Pcase=gin_sqlite` pass.
