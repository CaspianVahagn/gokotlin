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
- [x] `"x=$x"` (Int) → `"x=" + strconv.Itoa(x)`
- [x] `"${a}${b}"` (Strings) → `a + b`, no import
- [x] Double prints Kotlin-style for `1.0` (`1.0`, not `1`); verified in `.out`
- [x] `'c'` interpolates as the character, not its code
- [x] `"\$5"` prints `$5`; raw multiline string preserved byte-exact
- [x] Unused imports never emitted (Go error)
- [x] `./gradlew goldenTest` green incl. new cases
- [x] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: `StringConcatenationLowering`, `FlattenStringConcatenationLowering`
- pitfall: Go `fmt.Sprint(1.0)` gives `1`; Kotlin gives `1.0`; add an `rt` helper only if needed and record it in dialect.md
- pitfall: `Float` formatting precision (bitSize 32)
- pitfall: evaluation order of interpolated expressions is left to right
- dialect.md: floating-point to string rules

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `IrStringConcatenation` and `String.plus(Any?)` map to Go `+` with a per-type conversion (`codegen/Templates.kt`, `IrToGo.stringConcat`): `strconv.Itoa` / `FormatInt` / `FormatBool`, `string(c)`, `rt.FormatDouble` / `rt.FormatFloat`, `fmt.Sprint` for `Any`; constants are converted by the compiler and merged with adjacent literals, imports only when used. `rt/format.go` (+ `format_test.go`) reproduces Kotlin's `Double.toString` / `Float.toString`. `println(Double/Float/Char)` passes the Kotlin text (Q39). Evaluation-order hazard (a `var` read before a later call) is handled for templates too. Golden `templates`.
- Deviations from ticket/spec (+ ADR link): No `StringTemplateLowering.kt` / `ImportCollector.kt`: the IR node already is the concatenation and `ImportRegistry` already collects imports, so the mapping is in `IrToGo` + `codegen/Templates.kt`; `StringConcatenationLowering` / `FlattenStringConcatenationLowering` were evaluated and not needed. Nullable interpolation and `toString()` of classes stay reported (S3-09 / S3-12).
- Findings / open questions added to docs/open-questions.md: Q39 row updated (resolved for direct arguments); Q52 (surrogate pairs).
- Verification: `mise exec -- ./gradlew build` pass; `./gradlew check` pass (27 PASS incl. new `defaults_regression`, `args`, `args_order`, `toplevel_props`, `templates`; `int64_semantics` SKIP); `cd rt && gofmt -l . && go vet ./... && go test ./...` pass; new unit tests in `CallLoweringTest`; `LineCoverageTest` extended with the five cases (and with `var` / `const` declarations and the literals that initialise them). Changed existing goldens: `primitives.go` only (`println` of Double/Float now goes through `rt.FormatDouble` / `rt.FormatFloat`, Q39; its `.out` is unchanged).
