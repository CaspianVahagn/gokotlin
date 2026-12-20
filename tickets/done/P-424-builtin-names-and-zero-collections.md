# P-424 · Go builtin names always escaped; `zeroValue` of a read-only collection is the empty value (Q1075, Q1076)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (before 0.15) |
| Depends on | P-410 |
| Route | scout |
| Spec | docs/spec/04-type-system.md; docs/adr/0019-nullable-collections.md; docs/adr/0050-reified-zero-value.md |

## Goal
Two silently-wrong naming / nil cases found in P-410: a user name never hides a Go builtin, and a `zeroValue` the program makes is never a nil collection.

## Scope
- in, Q1075: `min`, `max`, `clear`, `close`, `delete`, `complex`, `real`, `imag`, `print`, `println`, `comparable`, `complex64`, `complex128` are escaped like `len` / `cap` / `copy` (`max_`) for every unexported Go name the program gives: locals, parameters, package-level `val` / `fun` / class, fields where they would hide a builtin. Sentinel recommendation (owner accepted 2026-12-20): move `GoNameRules.OTHER_BUILTINS` into `GoNameRules.PREDECLARED` (`compiler/backend/.../codegen/GoNames.kt`); drop the P-410 special case that then becomes redundant. Exported names do not change (`fun max` stays `Max`).
- in, Q1076: `zeroValue<T>()` of a non-null read-only `List` / `Collection` is `[]T{}`, of a non-null `Map` / `Set` (Go map form) `map[K]V{}`, as P-410 did for arrays and hash sets / maps (ADR-0019 invariant: every collection the program creates is non-nil; precedents P-325, P-340, P-410). Nullable collection types keep `nil`. `decodeJson<List<T>>` / `queryValue` keep working (`json.Unmarshal` overwrites the value).
- out: a nil that Go writes after creation (`decodeJson<List<T>>("null")`), the known P-340 gap; no change.

## Deliverables
- `GoNames.kt`, `ZeroValues.kt` (and the `IrToGo` / `GoTidy` spots that emit `var v T` for the zero value)
- golden `builtin_names_escaped` (new): local `val max = 10` next to `maxOf`, a parameter `min`, a local `clear` next to `m.clear()`, a private top-level `val close` and `fun max`, a local lambda `max` (the silently-wrong form), a public `fun max` (stays `Max`)
- golden `zero_value_collection_not_null` (new): `inline fun <reified T> z(): T = zeroValue<T>()`; `val xs: List<Int>? = z<List<Int>>()` gives `xs == null` false, same for `Set`, `Map`, `Collection`, and through a function result and a property
- regenerated goldens (rename-only for Q1075, checked with a token-level rename check), `reified_zero_value*` updated
- ADR-0050 second amendment (point 3), `docs/dialect.md`, CHANGELOG (Unreleased), Q1075 / Q1076 closed in `docs/close_questions.md`

## Acceptance criteria
- [x] both new goldens pass and their `.out` matches Kotlin semantics (`maxOf(3, 4)` is 4; `xs == null` false)
- [x] `goldenTest`, `goldenProdTest`, `:compiler:backend:test` green; `launcherSync` + `launcherCheck` OK
- [x] no exported Go identifier changes (export `.header` goldens and `export_api` unchanged)
- [x] Definition of Done (CLAUDE.md) satisfied; docs site text proposed to the sentinel

## Notes
- Locals are affected too (probe 2026-12-20): `val max = 10; maxOf(3, 4)` fails `go build` (`cannot call max (variable of type int)`).
- A literal `[]T{}` does not allocate; `map[K]V{}` does, accepted.

## Completion note (2026-12-20)

- Q1075: `GoNameRules.OTHER_BUILTINS` merged into `PREDECLARED` (`GoNames.kt`); the P-410 special case in `allCapsClashes` is gone (`needsEscape` covers it). A local escaped to `max_` skips the package-level names (`private fun max` is `max_` too, the local is `max__`; `nameLocals`). The soft-name rule of P-245 is unchanged: a local `min` / `delete` stays when the Go of its declaration does not use the builtin. Exported names unchanged (`fun max` is `Max`).
- Q1076: `ZeroValues.classify` gives `Zero.Empty` for a non-null read-only collection in slice / map form (`[]T{}`, `map[K]V{}`, also as a variable: `v := []string{}`, `ptr(v)` is `&v`); nullable collections keep nil. ADR-0050 second amendment, `docs/dialect.md`, CHANGELOG (Unreleased) updated; Q1075 / Q1076 in `docs/close_questions.md`.
- Goldens new: `builtin_names_escaped`, `zero_value_collection_not_null`. Regenerated: `header_cuts` (`close` -> `close_`, also in the `.kt.header` of a private function: no exported name), `default_arg_private_inline_cross_package`, `readable_all_caps_unexported` (field `MAX`: `max` -> `mAX`, since a field of that name is now also escaped), and structural (Q1076): `json_dsl`, `reified_zero_value`, `readable_zero_value_literal` (`var v []string` -> `v := []string{}`, `return nil` -> `return []string{}`).
- Deviations: none from the acceptance criteria; the field `MAX` result above is a consequence of one `PREDECLARED` set.
- Verification: see the scout report (goldenTest, goldenProdTest, backend/goast tests, launcherSync + launcherCheck, interopTest).
