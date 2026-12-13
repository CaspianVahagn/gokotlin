# P-290 · `decodeJson<T>()` and `queryValue<T>` / `queryValueOrNull<T>` (spec 08 §1, §2)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | P-276, P-279, P-289 |
| Route | scout |
| Spec | docs/spec/08-stdlib-dsls.md#2-encodingjson--gokotlinjson |

## Goal
Reified sugar over the target forms for collections and scalars.

## Scope
- in: `String.decodeJson<T>()` (collections, scalars), `db.queryValue<T>(sql, vararg args)`, `queryValueOrNull<T>`
- out: class targets (use `decodeJson(target)`)

## Acceptance criteria
- [ ] goldens extended (`json_dsl`, e2e `sql_dsl`)
- [ ] docs pages
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
—
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
