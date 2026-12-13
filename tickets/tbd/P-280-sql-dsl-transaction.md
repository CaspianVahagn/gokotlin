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
- [ ] e2e `sql_dsl`: commit, rollback on exception, rollback on `return` out of the block
- [ ] golden with the expected Go
- [ ] docs page section
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Rollback after Commit returns `ErrTxDone`, which is dropped (release-only cleanup, §7.3 #3).
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
