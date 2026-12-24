# P-470 · Enums: `ValueOf` through the name table, constants in the tables

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (enums) |

## Goal
An enum costs a few lines of Go, whatever its size.

## Evidence (0.18.0-alpha)
gokt-mqqt: 10 `XValueOf` functions with one `case` per entry are 243 lines (22 in the five projects, none called). `PayloadFormat(0x01, PUBLISH or WILL)` with two `const val` becomes `var propertyIdPayloadFormatPackets = func() int { return publish | will }()`: 38 variables. [smell analysis](../../docs/research/2026-12-generated-go-smells/README.md) B2, B3, details in `mqtt.md`.

## Scope
- in: `XValueOf` looks the name up in the enum's name table through an `rt` helper; it stays (it is exported API)
- in: an entry argument that reads `const val`s, also through operators, is a constant in the table
- out: leaving out `ValueOf` where nothing calls it

## Acceptance criteria
- [x] golden: `valueOf` of a known and an unknown name (same exception type and message), an enum with entry bodies, an enum with one entry, a nested enum
- [x] golden: entry arguments of a `const val`, `A or B`, a division by a `const val` that is zero (behaviour as today), a `val` with side effects (P-355, P-359: order and single evaluation unchanged)
- [x] no `func() int { ... }()` package variable is left for constant arguments
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
`ClassCodegen.kt` (`declareEnum`, `entryArgumentPure`). The cause of the second part is inferred, not proven: check with `irDump` first.

## Completion note

2026-12-24.

- `XValueOf` is `return X(rt.EnumOrdinal(xNames[:], name, "<name>"))` (`rt/enum.go`, table test `rt/enum_test.go`); same exception type, message and trace frames as before. An enum without entries no longer crashes the compiler (`empty const group`).
- An argument that reads `const val`s is a constant in the table (`entryArgumentInTable`, used by the statement lowering and `variableParameters`). Cause confirmed: the getter call of P-125 was not in `entryArgumentPure`. Only top-level `const val`s arrive as calls; companion, object and library ones are folded before, and the emitted Go is always a Go `const`, so no initialisation order or cycle question.
- Deviation (safety): the argument stays a package variable when the constructor does more with the parameter than store it (`val twice = p * 2`, `p.toByte()`) or when a `this(...)` argument combines a constant with a parameter (`this(a or b)` whose own arguments are `const val`s): Go would evaluate the expression on constants and reject an overflow or a division by zero that Kotlin does at run time.
- The criterion "a division by a `const val` that is zero (behaviour as today)": with a top-level constant that is a compile error today and after (Q1150), so the golden divides by a non-zero top-level constant (stays a variable) and by a companion zero (`ArithmeticException`).
- Numbers: `ColorValueOf` of the `enums` golden 16 -> 4 lines; gokt-mqqt 10 `ValueOf` 409 -> 40 lines (with `//line`), `ReasonCodeValueOf` 136 -> 4, `= func() int` package variables 38 -> 0, generated Go 13174 -> 12533 lines.
- Findings: Q1150, Q1151. Goldens: `enum_value_of_table`, `enum_const_arguments`; the other changed `.go` files change by the `ValueOf` shape only.
- Verification: `./gradlew :compiler:backend:test goldenTest`, `(cd rt && go vet ./... && go test ./...)`, `./gradlew launcherSync`.
