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
- [x] NULL into `queryValue<Time>` is the documented error; `queryValueOrNull<Time>` gives null; non-NULL gives the time
- [x] KDoc matches the behaviour; Definition of Done (CLAUDE.md)

## Completion note
- Date: 2026-12-19
- Summary: option (a) of the brief. Every `queryValue` / `queryValueOrNull` form (DB, Tx, ctx forms, Conn ctx forms, ten in all) returns `scannedValue(v)`: a value that is nil after the scan although `T` is non-null is the scan error `sql: Scan error on column index 0: converting NULL to a non-null value is unsupported` (a `GoError`, `errors.New`; `database/sql` itself names the column and type, which the helper cannot). A nullable `T` (its `zeroValue` is null) keeps the null. For a number, `String`, `Boolean`, `ByteArray` nothing is emitted: `v == null` of a non-null primitive folds to `false`, and `IrToGo.whenStmt` now drops an `if` whose test emitted as the Go literal `false` (with its else as the rest), so the Go of `queryValue<Long>` is unchanged. Why (a) and not (b): no new intrinsic or backend work for the scan target; (b) is Q985 (it also removes the two extra allocations, which stay here).
- Deviations: one small backend change (the `if false` drop) so the check leaves no dead code for numbers. For `queryValue<Long?>` / `<Time?>` the Go has `if v == nil { var zero *int64; if zero != nil {..} }` (Q985).
- Findings: Q980 closed, Q985 (reified scan-target intrinsic; the nullable-instantiation Go).
- Verification: `goldenTest -Pcase=sql_query_value_time` (new: Long, Long?, Time, Time?, `queryValueOrNull<Time>` on a Tx), `sql_dsl`, `ptr_go_struct_variable`, `docs_interop_examples` PASS; `e2eTest -Pcase=sql_dsl` PASS (new: Time of a DATETIME column, NULL into `Time` and `queryValueOrNull<Time>` throw, `Time?` is null, no row is null); `:compiler:backend:test` PASS.
