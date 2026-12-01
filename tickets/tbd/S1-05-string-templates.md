# S1-05 · String templates

| Field | Value |
|---|---|
| Stage / WP | S1.5 (plan) |
| Depends on | S1-01 |
| Route | drone |
| Spec | docs/spec/03-core-language.md#functions--lambdas-s1-06--s1-09 (lowering order in docs/spec/01-pipeline.md#lowering-order); plan §S1.5 |

## Goal
Lower `"a $x b ${expr}"` to Go string concatenation or `fmt.Sprint`/`strconv` calls, with minimal imports.

## Scope
- in: `String` parts concatenated with `+`; `Int`/`Long` → `strconv.Itoa`/`FormatInt`; `Double`/`Float` → `strconv.FormatFloat` or `fmt.Sprint`; `Boolean`; `Char` → `string(r)`
- in: `Any`/other types → `fmt.Sprint(x)`; nested templates; multiline triple-quoted raw strings; escapes (`\$`)
- in: imports added only when used; flatten adjacent literals
- out: `toString()` on user classes → S3-12; nullable interpolation (`null` prints) → S3-09; `String.format` → out of POC

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/StringTemplateLowering.kt` (new) – wraps `StringConcatenationLowering`/`FlattenStringConcatenationLowering` output
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/ImportCollector.kt` (new or extended) – `strconv`, `fmt`
- `tests/golden/templates.kt` + `.out` + `.go` (new)

## Acceptance criteria
- [ ] `"x=$x"` (Int) → `"x=" + strconv.Itoa(x)`
- [ ] `"${a}${b}"` (Strings) → `a + b`, no import
- [ ] Double prints Kotlin-style for `1.0` (`1.0`, not `1`); verified in `.out`
- [ ] `'c'` interpolates as the character, not its code
- [ ] `"\$5"` prints `$5`; raw multiline string preserved byte-exact
- [ ] Unused imports never emitted (Go error)
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: `StringConcatenationLowering`, `FlattenStringConcatenationLowering`
- pitfall: Go `fmt.Sprint(1.0)` gives `1`; Kotlin gives `1.0`; add an `rt` helper only if needed and record it in dialect.md
- pitfall: `Float` formatting precision (bitSize 32)
- pitfall: evaluation order of interpolated expressions is left to right
- dialect.md: floating-point to string rules

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
