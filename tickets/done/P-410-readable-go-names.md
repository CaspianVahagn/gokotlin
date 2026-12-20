# P-410 · Readable Go names: field `_`, false renames, receiver vs parameter, zero values, all-caps (Q599, Q607, Q705, Q710, Q867)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | — |
| Route | major |
| Spec | plan §3.2 (naming), D22; docs/dialect.md (Go names); CLAUDE.md DoD 3 |

## Goal
The generated Go keeps Kotlin names where Go allows them, so the Go shape settles once before beta (owner: one ticket before beta; output-only, no exported name changes).

## Scope
- in: Q599: the field behind a property with accessors drops the `_` when no method or field of the struct (and its embedded structs) has that Go name. Q607: a composite-literal key (`tasks:`) is not a use of a package name, so `tasks` is not renamed. Q705: the receiver avoids the parameter names of its class's methods (initials first, as P-284 does for `testing.T`), so parameters keep their Kotlin names. Q710: `zeroValue<T>()` with a known `T` is the Go literal (`""`, `0`, `false`, `int64(0)`, typed `nil`); empty arrays / maps allowed where a value can be made. Q867: an unexported all-caps word of 2+ letters (`URL`) is lower case (`url`), with a clash check.
- out: exported names (unchanged by every rule here); the marker-method collision Q861 (closed as accepted).

## Solution (decided with the owner 2026-12-19)
One naming pass in the existing `GoNameRules` / IrToGo renaming, each rule with its own golden; update the goldens in one go and check each diff is a rename only (python check as in P-403: every changed line differs only by the renamed identifiers).

## Acceptance criteria
- [x] one golden per rule (`readable_field_no_underscore`, `readable_literal_key_not_package`, `readable_receiver_avoids_params`, `readable_zero_value_literal`, `readable_all_caps_unexported`)
- [x] all other golden updates are rename-only (scripted check in the completion note)
- [ ] goktmark parity 0 differences (sentinel); [x] `gokt/` regenerated (launcherSync) and `launcherCheck` green
- [x] Q599, Q607, Q705, Q710, Q867 closed
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: text proposed to the sentinel)

## Completion note
- Date: 2026-12-20
- Summary (one rule each, `GoNaming` / `ScopeNames` / `GoTidy`; no exported Go name changes):
  - Q599: `GoNaming.nameMembers` gives the field behind accessor methods the property's name (`label`, method `Label()`) when no other member entry of the class wants or has it, it is not taken by the superclass's member scope (markers, `self`, the base accessor, wrapper names included), no subclass in the same Go package (main sources only for a main class) can give a member that unexported name (`subclassNames`), the class and its superclasses embed no `@GoEmbedded` struct of the program (promoted names), and it is no keyword / predeclared name; otherwise `label_` as before. `lateinit` and `by lazy` fields follow. Library headers record the new `field=` names.
  - Q607: `KeyValue.field` (goast) marks the key of a struct literal; `ScopeNames.of` skips it and `renamedOnly` compares it as it is. Set at every struct-literal site of the backend (constructors, captures, key structs, tuples, `rt.ClassInit`, hashed entries, pair results); map literal keys and `@GoIntrinsic` templates stay scoped (unknown kind: the cautious reading).
  - Q705: `GoNaming.receiver` avoids the parameter names of the class's own methods and accessors, of the fake overrides that forward to an interface default, and of enum entry bodies: first letter, else the initials of two or more letters (P-284's rule, now general), else the first letter + `_`. Constructor parameters do not count (P-245 already keeps them where the constructor does not name the value).
  - Q710: `GoTidy` writes `*new(T)` as the Go literal where the value is only stored (`=` / `:=` value, `var`, `return`, composite-literal element or value): untyped when the declared type that takes it is `T` (`return 0`, `return nil`, element of `[]int64{0, 7}`), else typed (`int64(0)`, `(*int64)(nil)`, `""`, `false`, `0.0`). Operands, arguments, indices and `&` keep `*new(T)` (a literal would be a constant Go checks at compile time: `n / int64(0)`, `uint(0) - 1`). `ZeroValues.Zero.Empty`: a non-null array is `[]T{}` (a nil slice is the `null` of `IntArray?`), a hash-keyed read-only `Set` / `Map` `rt.HashSetOf[E]()` / `rt.HashMapOf[K, V]()`; both were diagnostics. ADR-0050 amended.
  - Q867: `GoNameRules.withCase` lowers an unexported all-caps word of 2+ letters (`URL` -> `url`, `HTTP2` -> `http2`); `GoNaming.allCapsClashes` puts back the P-367-era `uRL` when the lower case name is wanted by another entry (test-source entries are not looked at from a main entry, P-336), taken, reserved, escaped (`int`), a Go builtin at package level (`max`, `GoNameRules.OTHER_BUILTINS`), an import or package qualifier, `main` / `ctx` / `context`, or a subclass member's name.
  - Goldens: the five above; `reified_zero_value_class` (the `IntArray` case is no error now), `naming_real_clash` (comment), 73 `.go`, 7 `.header` regenerated; `tests/interop/consumer/lib/shapes/Shapes.go` re-exported. Unit tests: `ScopeNamesTest.theFieldKeyOfAStructLiteralIsNoNameOfAScope`, three `GoTidyTest` cases for the zero literal.
  - Docs: `docs/dialect.md` (Names table and paragraph, class / lateinit / override / open-class rows, `zeroValue` paragraph), `docs/spec/04-type-system.md`, `docs/spec/06-go-interop.md`, ADR-0050 amendment, CHANGELOG Unreleased / Changed. Docs site left to the sentinel (text in the major report).
- Deviations from ticket/spec (+ ADR link): Q710's literal applies only where the value is stored or returned (`len(*new(string)) == 0` of `zeroValue<String>().isEmpty()` stays), a constant elsewhere could turn a Kotlin run-time error into a Go compile error ([ADR-0050](../../docs/adr/0050-reified-zero-value.md) amendment). Q705: when both the first letter and the initials are parameter names (one-capital class `Point` with `plus(p: Point)`) the receiver is `p_`. Q599: the second half of the row (a local renamed for the whole Go declaration) is unchanged (P-245's per-declaration check).
- Findings / open questions added to docs/open-questions.md: Q1075 (a package-level `max` / `min` / `clear` / ... hides the Go builtin the stdlib templates call: `private fun max` + `maxOf(3, 4)` prints 7, silently wrong, pre-existing), Q1076 (`zeroValue<List<T>>()` is a nil slice, read as `null` in a `List<T>?`, silently wrong, pre-existing since P-289). Q599, Q607, Q705, Q710, Q867 moved to docs/close_questions.md.
- Verification:
  - `./gradlew goldenTest -Pcase=` each of the five new cases -> pass; `./gradlew goldenTest -PupdateGolden` then `./gradlew goldenTest` -> 691 passed, 0 failed; no `.out` changed.
  - Rename-only check: `python3 -I /tmp/p410tools/rename_check.py <repo> tests/golden tests/debug` (tokenises old and new Go, whitespace ignored; non-identifier tokens equal; no exported identifier changes; per top-level declaration and namespace -- scope, selector, literal key -- the old -> new map over all identifiers is a function and injective) -> `changed .go files: 73; rename-only: 72; structural: 1; rename problems: 0`; the structural one is `reified_zero_value.go` line 18 `*new(int)` -> `0` (Q710). Pairs: 42 `x_ -> x` (fields), 4 `x -> x_` + their swapped parameters (receivers), 3 all-caps (`bASE`, `hIDDEN`, `nOTE`), `sound_2 -> sound_` (an override's field, the base's is `sound` now), `t -> tk` (receiver initials). The export goldens (`export_inherit`, `export_types`) change only unexported field names.
  - `./gradlew goldenProdTest` -> 678 passed, 0 failed, 13 skipped.
  - `./gradlew :compiler:goast:test :compiler:backend:test` -> pass.
  - `./gradlew launcherSync` -> 5 files of `gokt/` regenerated, rename-only by the same check (receivers `bf`, `ct`, `ns`, `tm`; `aPPENDS -> appends`, `kEPT -> kept`; fields); `./gradlew launcherCheck` -> `check-launcher: OK`.
  - `./gradlew interopTest` -> first run failed only on `consumer_lib` (`gokt export --check`: the committed `tests/interop/consumer/lib/shapes/Shapes.go` was stale, fields `name_` -> `name`); regenerated with `gokt-jvm export --out ../consumer/lib` (rename-only by the same check), then 10 passed, 0 failed; `export_api` (`api-check --strict` against `api.txt`) passes unchanged.
  - goktmark parity and e2e: sentinel.

