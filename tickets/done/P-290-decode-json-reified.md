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

## Completion note (2026-12-13)
- Summary: `String.decodeJson<T>()` and `ByteArray.decodeJson<T>()` (`stdlib/ext/json/Json.kt`, `var v = zeroValue<T>(); unmarshal(.., ptr(v))`, Go `var v []string; rt.Check(json.Unmarshal([]byte(text), &v))`); `queryValue<reified T>` and `queryValueOrNull<reified T : Any>` on `DB`, `Tx` (plain and ctx forms) and `Conn` (ctx form) in `stdlib/ext/sql/Sql.kt`. `queryValue` is `QueryRow(..).Scan(&v)` (ErrNoRows throws, `isNoRows`); `queryValueOrNull` reads `Query` + `rows.Next()` like `queryFirstOrNull`, so no recover closure. No overload ambiguity with `decodeJson(target)` (the target forms take a parameter). Class `T` is rejected by the P-289 diagnostic at the call (no extra check).
- Tests: golden `json_dsl` extended (`List<String>`, `Map<String, Long>`, `Int`, `Long?` from `String` and `ByteArray`, invalid JSON), new negative golden `json_decode_class` (same message as `reified_zero_value_class`, through `decodeJson`), e2e `sql_dsl` extended (count, String, no rows, NULL into `Long?`, NULL into `Long` is a scan error, Tx form, ctx form).
- Docs: `docs/dialect.md` JSON and sql sections. Docs-site pages are left to the sentinel.
- Deviations: none. Findings: Q721 (an empty vararg at a call site is emitted as a `_t := []any{}` temporary, noise), (rt.NonNil is the P-278 form, Q691, no finding) (`QueryRow` still goes through `rt.NonNil(..)` in this tree).
- Verification: `goldenTest -Pcase=` `json_dsl`, `json_decode_class`, `sql_dsl`, `reified_zero_value`, `reified_zero_value_class`; `e2eTest -Pcase=sql_dsl`; `:stdlib:checkStdlibExt` pass.
