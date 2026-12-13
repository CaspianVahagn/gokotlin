# P-278 · Built-in `bind.nonNull` entries for slog, sql and testing (spec 08 X4)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | — |
| Route | scout |
| Spec | docs/spec/08-stdlib-dsls.md#07-cross-cutting-prerequisites |

## Goal
Go functions documented to never return nil are non-null in the stubs, so the DSLs and users need no `!!`.

## Scope
- in: `NON_NULL_DEFAULTS` in `launcher/src/main/kotlin/StubGen.kt`: `slog.New`, `slog.NewJSONHandler`, `slog.NewTextHandler`, `DB.BeginTx` / `Conn.BeginTx` (Tx), `DB.QueryRow` / `QueryRowContext` and the `Tx` forms (Row), `testing.T.Context`; check each against the Go doc text; gokt/ regenerated
- out: other packages

## Acceptance criteria
- [x] launcher test per entry (as `BindingTest`), the stub shows the non-null type (slog, sql; the testing entries are not made, Q689)
- [x] a golden or e2e that calls each without `!!` (golden `nonnull_defaults_dsl`, e2e `gin_sqlite` without `!!`)
- [x] `launcherSync`, `launcherCheck` green
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
One ticket for all entries (§7.3 #14). Before sql transaction (P-280), slog (P-283), testing phase 2 (P-285) freeze their signatures.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note
- Date: 2026-12-13
- Summary: `NON_NULL_DEFAULTS` (`launcher/src/main/kotlin/StubGen.kt`) gets `log/slog.New` / `NewJSONHandler` / `NewTextHandler`, `database/sql.DB.BeginTx` / `Conn.BeginTx`, `DB.QueryRow` / `QueryRowContext`, `Tx.QueryRow` / `QueryRowContext`, `Conn.QueryRowContext`; `gokt/` regenerated (`launcherSync`). Launcher test `the P-278 defaults make the results of slog and sql non-null in the stubs` (`BindingTest.kt`), golden `nonnull_defaults_dsl` (output of both handlers), `go_struct_value_to_any.go` regenerated (`rt.NonNil` around `slog.New` / `NewTextHandler`), e2e `gin_sqlite` drops its three `!!`. `docs/dialect.md` (bind.nonNull paragraph) updated.
- Deviations: `testing.T/B/F.Context` is NOT listed: the stubs declare it on the interface `testing.TB` only and the mechanism rejects interface methods (Q689); the criterion for testing is open and P-285 is affected. `DB.Begin` not listed (not in scope).
- Findings: Q689..3 in `docs/open-questions.md`.
- Docs site: `../gokotlinDocs/src/content/docs/` pages on `bind.nonNull` (interop) need the new always-listed entries; not edited by the scout.
- Verification: launcher tests (`gokt-jvm test` in launcher/) pass; `launcherSync`; `goldenTest -Pcase=nonnull_defaults_dsl`, `go_struct_value_to_any`, `go_ptr_receiver_temp` pass; `e2eTest -Pcase=gin_sqlite` passes; `launcherCheck` see the scout report.
