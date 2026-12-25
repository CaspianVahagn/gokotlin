# P-571 · Make a defined Go string or bool in Kotlin, print a defined Go scalar without `String()`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | P-540 |
| Route | scout |
| Spec | docs/spec/04 (interop), docs/dialect.md (P-64, P-444) |

## Goal
A defined Go string or bool (`type Name string`, `type On bool`) is made as a defined integer is: `Name("a")`, `On(true)`.

## Evidence (found by P-540; 0.19.0-alpha has it too)
- `Name("a")`, `On(true)`: `Too many arguments for 'constructor(): Name'`. A value comes only from Go: a constant or a function of the package. Since P-540 such a type is a map key
  (`Map<Name, Int>`), so a lookup by a text of the program needs the conversion.
- `"level $High"` and `"n: " + name` of a defined scalar without a `String()` method: `unsupported: value of type ... in a string template`; `println(High)` works.

## Scope
- in: the conversion from `String` / `Boolean` and back (`toString()` of a type without `String()` is its text; decide the name for a type that has one); constant folding as `FileMode(..)` has it, so a
  literal key written twice (`mapOf(Name("a") to 1, Name("a") to 2)`) stays one key (`IrToGo.goScalarConstant`)
- in: a defined float from a `Double`, if it has none
- in: the string template of a defined scalar without `String()`

## Acceptance criteria
- [x] Goldens for the cases above
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: the stub of a defined string type has `constructor(value: String)` and `toPlainString()`, of a bool type `constructor(value: Boolean)` and `toBoolean()` (`StubGen.textConversions`; `gokt/` regenerated). A template, `+` and `toString()` of a defined scalar without `String()` is a conversion and the formatter of Go (`IrToGo.goValueText`), `rt.ToString` where the type has an `Error` or `Format` method. `println` of a defined float prints `2.0` as a template does. The two notations of one key (`Name("a")` twice, `Low` and `Name("low")`) are one entry of a map literal (P-572). `StringBuilder.append(Any?)` takes the text of every value (an enum, a Short, an exception, a Go value were Go that does not compile).
- Deviations from ticket/spec (+ ADR link): the reader of a string is `toPlainString()`, not `toString()`, which is the type's `String()` where it has one.
- Findings / open questions added to docs/open-questions.md: none.
- Verification: e2e `go_defined_scalars` (a local Go module with every basic kind), goldens `go_defined_text`, `string_builder_append_any`, `StubGeneratorTest`.
- Docs site: not changed in this lane (shared sources in `../gokotlinDocs`); the text for its pages is in the report to the sentinel.
- The expected output of `go_defined_scalars` was taken from the run of the Go program and checked by eye against the rules of the ticket: there is no JVM form of a Go package.
