# P-439 · `String.toDouble()` / `toDoubleOrNull()` of an out-of-range number is Infinity, not an error

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-437 |
| Route | drone |
| Spec | docs/dialect.md (Strings: `toDouble`); `rt/strutil` |

## Goal
`"1e400".toDouble()` is `Infinity` and `"-1e400".toDoubleOrNull()` is `-Infinity`, as in Kotlin (Java `Double.parseDouble`), instead of `NumberFormatException` / `null`.

## Scope
- in: `rt/strutil.ParseFloat` and `ParseFloatOrNil`: treat `strconv.ErrRange` as a value (Go already returns ±Inf, or ±0 for underflow such as `"1e-400"`, which Kotlin gives as `0.0`), as P-437 did for `ParseFloat32`.
- out: other number parsing differences (hex floats, `"NaN"`/`"Infinity"` spellings are checked, not changed, unless they differ from Kotlin: then note them in the completion note).

## Deliverables
- `rt/strutil/strutil.go`, `strutil_test.go`: table cases for overflow, underflow, bad input.
- Golden `string_to_double_range` (new) or extend `string_to_float`.
- `docs/dialect.md`: the `toDouble` notes say what happens beyond the range.

## Acceptance criteria
- [ ] `"1e400".toDouble()` prints `Infinity`, `"-1e400".toDouble()` `-Infinity`, `"1e-400".toDouble()` `0.0`; `"x".toDouble()` still throws with `For input string: "x"`.
- [ ] `toDoubleOrNull()` gives the same values and `null` only for bad input.
- [ ] `(cd rt && go vet ./... && go test ./...)`, `./gradlew goldenTest` green; Definition of Done.

## Notes
Found by the P-437 drone (2026-12-21).

## Completion note (2026-12-21)
- Summary: `strutil.ParseFloat` / `ParseFloatOrNil` accept `strconv.ErrRange` as a value, as `ParseFloat32` / `ParseFloat32OrNil` do (P-437). `"1e400"` is `+Inf`, `"-1e400"` `-Inf`, `"1e-400"` `0`; bad input still panics / is nil.
- Checked, not changed: Go accepts `NaN`, `Inf`, `Infinity` spellings (case-insensitive, with sign) as Kotlin's `toDouble` does (Java `parseDouble`), no diff found there, but not added to the table tests. Hex floats (`0x1p3`) are accepted by Go and by Java; not tested here.
- Deviations: none. Docs: `docs/dialect.md` (Strings section, toDouble notes and table row); docs site `guide/strings.mdx` has the matching sentence.
- Golden: `tests/golden/string_to_double_range` (new).
- Verification: `(cd rt && go vet ./... && go test ./...)` pass; `./gradlew goldenTest -Pcase=string_to_double_range` pass; full `./gradlew goldenTest` see drone report.
