# P-276 · `gokotlin.json`: toJson, decodeJson(target), forEachJson, jsonDecoder/jsonEncoder (spec 08 §2)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | — |
| Route | scout |
| Spec | docs/spec/08-stdlib-dsls.md#2-encodingjson--gokotlinjson |

## Goal
JSON encode/decode without `ptr` / byte-array noise, as inline functions over `encoding/json` that compile to the hand-written Go of §2.3.

## Scope
- in: `value.toJson()`, `toJsonIndented`, `String.decodeJson(target)` (class, `Map`, `List` overloads; fills and returns the target), `forEachJson`, `w.jsonEncoder { }`, `jsonDecoder`, `isValidJson`, `jsonSyntaxOffset`; a docs page with the `@GoTag` forms and the element-defaults note (decoded list/map elements of classes get Go zero values, §2.1)
- out: `decodeJson<T>()` (P-290), JSON tree helpers (not planned, §7.3 #9)

## Acceptance criteria
- [ ] golden `json_dsl`: every function, expected Go as in §2.3 (no `rt.Ptr` / `[]byte` round trips), invalid JSON caught as `GoError`
- [ ] e2e `json` extended or a new `json_dsl` app
- [ ] docs page `guide/json` (docs site) + `docs/dialect.md` stdlib section
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Probed (P8, P11): no compiler work needed. Package layout as `stdlib/ext/http/Http.kt`. Check §2 'Idea / From / Verdict' table for rejected forms (no `fromJson<User>()`, no `toJson { pretty }`). The toolchain's `encoding/json` may be built from `v2_*.go` (P9: `RawMessage` is `jsontext.Value`).
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
