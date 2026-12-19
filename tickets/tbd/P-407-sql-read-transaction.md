# P-407 · `db.readTransaction { }` (read-only transaction) and a warning for a transaction with a single statement

| Field | Value |
|---|---|
| Stage / WP | post-POC (SQL DSL, owner request 2026-12-19 after P-398) |
| Depends on | — |
| Route | major (the warning is an IR analysis); the DSL function alone is scout work |
| Spec | `stdlib/ext/sql/Sql.kt` (`transaction`), ADR-0038 (optional stdlib packages), docs/research/2026-12-alloc-leak-smells.md "P-398" (why read transactions matter) |

## Goal
A program can say that a transaction only reads, and the compiler points out a transaction that has no effect.

## Scope
- in, DSL: `DB.readTransaction(ctx) { ... }` (and the forms `transaction` has: with / without `ctx`, `Conn` if it exists) = `BeginTx(ctx, &sql.TxOptions{ReadOnly: true})`, same commit / rollback / panic handling as `transaction`; inside, the same `Tx` API. A write in a read-only transaction is the driver's error (SQLite: `attempt to write a readonly database` with `_txlock` / `query_only`; verify what modernc / mattn sqlite do with `ReadOnly: true` and document it).
- in, warning: a `GoktDiagnostic` warning (`.kt:line:col` of the `transaction` / `readTransaction` call) when the block provably runs exactly one statement: the lambda body (after inlining is not available; analyse the IR of the lambda) is a single call of a `Tx` query / exec member of `gokotlin.sql` (`queryAll`, `queryFirst`, `queryValue`, `exec`, `forEachRow`, ...) with no loop, no branch, no call that receives the `Tx` (or a `Queries(this)`-style wrapper whose methods run statements: then no warning, the analysis does not look into user classes). Text: "this transaction runs a single statement; a single statement is atomic on its own: call it on the DB, or keep the transaction for consistency with the surrounding code". Never a rewrite: the transaction stays. No warning when unsure (false negatives are fine, false positives are not). IR-based only (no source text matching).
- out: automatic removal or downgrade of transactions (not semantics-preserving: P-398 discussion, owner 2026-12-19); read pools / WAL configuration (project-side).

## Acceptance criteria
- [ ] golden or e2e: `readTransaction` reads, a write inside fails with the driver's error, commit / rollback as `transaction`
- [ ] golden (diag kind or warning in `.err`/stderr): warning for a one-statement block (both `transaction` and `readTransaction`), no warning for two statements, a loop, a branch, a helper that receives the `Tx`, a `Queries(this)` wrapper
- [ ] docs: `docs/dialect.md`, docs site `interop/dsl/sql.mdx` (read transactions: snapshot, not rollback; one-connection pools serialise)
- [ ] Definition of Done (CLAUDE.md) satisfied
