# P-283 · `gokotlin.slog`: jsonLogger, textLogger, attr, ifEnabled + docs page (spec 08 §4)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | P-278 |
| Route | scout |
| Spec | docs/spec/08-stdlib-dsls.md#4-logslog--gokotlinslog |

## Goal
A small slog helper package; the docs teach Go's key-value form `log.info("m", "k", v)`.

## Scope
- in: `jsonLogger { }` / `textLogger { }` (receiver: the bound `HandlerOptions`), `attr(k, v)`, `ifEnabled(level) { }`; docs page incl. the warning that a Kotlin `Pair` (`"k" to v`) is not a key-value pair (U6, verify by running it)
- out: logger names, a config builder (rejected)

## Acceptance criteria
- [ ] golden `slog_dsl` (text handler, deterministic output without time)
- [ ] docs page + `docs/dialect.md`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
P-270 made `Attr` values work in `...any`.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
