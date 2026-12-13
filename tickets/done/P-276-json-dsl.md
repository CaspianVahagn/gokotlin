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
- [x] golden `json_dsl`: every function, expected Go as in §2.3 (no `rt.Ptr` / `[]byte` round trips), invalid JSON caught as `GoError`
- [x] e2e `json` extended or a new `json_dsl` app
- [ ] docs page `guide/json` (docs site; NOT done by the scout, outline in the completion note) + `docs/dialect.md` stdlib section
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Probed (P8, P11): no compiler work needed. Package layout as `stdlib/ext/http/Http.kt`. Check §2 'Idea / From / Verdict' table for rejected forms (no `fromJson<User>()`, no `toJson { pretty }`). The toolchain's `encoding/json` may be built from `v2_*.go` (P9: `RawMessage` is `jsontext.Value`).
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note
- Date: 2026-12-13
- Summary: new extension `stdlib/ext/json/Json.kt` (package `gokotlin.json`, header `gokt-ext-go: encoding/json io`, all `inline`; picked up automatically by `syncExtResources`, no registration). API: `Any?.toJson()`, `toJsonIndented(indent)`, `String`/`ByteArray.decodeJson(target)` for `T : Any`, `Map<K,V>`, `List<E>`, `isValidJson()`, `Reader.forEachJson(make) { }`, `Reader.jsonDecoder { }`, `Writer.jsonEncoder { }`, `GoError.jsonSyntaxOffset: Long?`. Golden `tests/golden/json_dsl`, e2e app `tests/e2e/json_dsl` (new, so `tests/e2e/json` is unchanged), section "JSON DSL" in `docs/dialect.md`.
- Deviations: the docs-site page `guide/json` is not created (brief: outline only, in the scout report). No ADR needed.
- Findings: Q678..Q681 in `docs/open-questions.md`.
- Verification: `goldenTest -Pcase=json_dsl`, `http_dsl`, `http_dsl_server`, `ext_star_imports_together`, `ext_moved_names` pass; `e2eTest -Pcase=json_dsl` passes; `:stdlib:checkStdlibExt` passes. Full gate left to the sentinel. `gofmt -l` empty, `go vet` clean on the golden output.
