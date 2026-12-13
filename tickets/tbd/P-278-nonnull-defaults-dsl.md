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
- [ ] launcher test per entry (as `BindingTest`), the stub shows the non-null type
- [ ] a golden or e2e that calls each without `!!`
- [ ] `launcherSync`, `launcherCheck` green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
One ticket for all entries (§7.3 #14). Before sql transaction (P-280), slog (P-283), testing phase 2 (P-285) freeze their signatures.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
