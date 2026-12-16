# P-352 · `is Number` (and `as Number`) on `Any` is unsupported

| Field | Value |
|---|---|
| Stage / WP | post-POC (found in P-351) |
| Depends on | — |
| Route | major (type tests / casts) |
| Spec | docs/dialect.md (casts, numbers), S3-08 |

## Goal
`when (x) { is Number -> x.toDouble() }` and `if (x is Number)` on an `Any` compile, as in Kotlin.

## Scope
- in: `is Number` / `!is Number` / `as Number` / `as? Number` with an `Any` / `Any?` / type-parameter operand: a Go type switch case over the Go types Kotlin's numbers map to (`int`, `int64`, `int16`, `int8`, `float64`, `float32`, and the boxes/unsigned forms where they are `Number` in Kotlin; `Char` is not a `Number`), and `Number`'s members on the narrowed value (`toInt()`, `toLong()`, `toDouble()`, ...). Today: "unsupported: type kotlin.Number".
- out: `Number` as a declared parameter / property type of user code if that needs a Go interface (report and ticket separately if so).

## Acceptance criteria
- [x] golden `is_number_type_test` (new; named `is_number_type`, see the completion note): every numeric type, `Char` and `String` negatives, a type-switch branch next to other branches, `as?`, the members on the smart-cast value.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Found while writing golden `when_is_var_subject_assign` (P-351 completion note, "Noticed").

## Completion note (2026-12-16)
- `Number` / `Number?` are Go's `any` (`TypeMapper.anyType` / `isNilable`, new `TypeMapper.isNumber`, `NUMBER_CLASSES`, `numberGoTypes()`), holding an `int8`, `int16`, `int`, `int64`, `float32` or `float64`. Unsigned types (no `Number` in Kotlin nor in the stdlib here), `Char` (`rune`), enums and value classes (named Go types) are not among them; a class of the program cannot extend `Number` (ClassCodegen already rejects a library superclass), so the six types are complete.
- Type tests and casts (`IrToGo`): `is` / `!is` / `is Number?` of an `Any`, `Any?`, interface value or type parameter are `rt.IsNumber(x)` / `!rt.IsNumber(x)` / `rt.IsNumberOrNil(x)`; `as Number` / `as? Number` / `as Number?` are `rt.AsNumber` / `rt.AsNumberOrNil` / `rt.AsNumberOrNilCast` (`numberCast`), the result is the operand itself (a `Number` is an `any`); the smart cast to `Number` and a cast of a value already typed `Number` are the operand; a guaranteed `as Number` (P-344) too. A primitive / box / `null` operand (P-184 path, `valueOperandOperator`, `staticAnswer`): `i is Number` of an `Int` is the constant `true`, of a `Char` `false`; `n as Number` is `any(n)`, a box `rt.AnyOrNil(n)`, a non-number the rt cast. A type switch branch `is Number` is `case int8, int16, int, int64, float32, float64:` (types listed by earlier branches drop out; a case of several types does not narrow, the body reads the subject's `any`). `if (x is Number)` is a plain `if rt.IsNumber(x)` (no comma-ok form exists for a set of types).
- Members: `Number.toByte()` ... `toDouble()` carry `@GoIntrinsic` in `stdlib/src/kotlin/Number.kt` (`rt.NumberToByte(n)` ... `rt.NumberToDouble(n)`, rt/number.go); the overrides in `Int`, `Double`, ... have none, so a static primitive receiver keeps codegen.Operators' conversion. The rt helpers convert by the dynamic type with the semantics of the static members (integer truncation / widening, `rt.DoubleToLong` saturation and NaN for float to integer, `toShort` / `toByte` of a float through `toInt()`). `toString()` / `hashCode()` / `equals()` of a `Number` (fake overrides of `Any`'s) are `anyCall`'s `rt.ToString` / `rt.HashCode` / `rt.Equals`; `println(n)` and `==` go through `rt.ToString` / `rt.Equals` as for an `Any`.
- A constant into a `Number` keeps its Go type as into an `Any` (`exprAs`: `f(2L)` is `f(int64(2))`, also an `Opt` into a `Number`). The operands of `rt.Equals` (`referenceEquality`) keep the type of a non-default constant (`m == 3L` was `rt.Equals(m, 3)`), which also fixes `a == 3L` of an `Any` holding the `Int` 3 (was `true`, silently wrong; CHANGELOG Fixed).
- `Number` as a declared parameter / property / result / element / `T : Number` bound needed no Go interface: it is `any` like `Any`, in scope.
- Deviation: the golden is `is_number_type`, not `is_number_type_test`: a `<name>_test.kt` source becomes the Go test file `<name>_test.go` (Q333, by design), so the case had no non-test Go file to run.
- Golden `is_number_type` (new): all six number types, `Char`, `String`, `Boolean`, `UInt`, an enum, a value class and null through `is` / `!is` / `is Number?` / `as?` / a type parameter; a type switch with `is Number` next to `is String` / `is Char` and after `is Int`; the six members on the smart-cast value (truncation, saturation, NaN, `1e10` through the 64-bit `Int`); `as Number` / `as Number?` with the `ClassCastException` / `NullPointerException`; `Number` parameters, `List<Number>`, `vararg Number`, a `Number?` with `?.`, a data class property, a `Number` result of mixed branches, `T : Number`, primitive and box operands, a guaranteed cast, nested narrowing, printing, `==`, `hashCode()`.
- Findings: Q826 (silently wrong, pre-existing: constants lose their type where Kotlin's type is `Comparable<*>`, e.g. `listOf(4L, 5.5f, 7u, null)`), Q827 (`Number.toShort()` follows Kotlin while `Double.toShort()` is still Q209's plain conversion).
- Verification: `goldenTest -Pcase=is_number_type` PASS; full `goldenTest` 578 passed, 0 failed (no existing golden changed); `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean / ok; `:compiler:backend:test` and `:stdlib:build` pass; `:compiler:driver:test --tests gokotlin.driver.NestedClassesLeakTest` PASS; `launcherSync` leaves `gokt/` unchanged.
- Docs: `docs/dialect.md` (Casts table and bullets: `Number`). The docs site pages (`guide/basics.mdx` numbers, `guide/control-flow.mdx` / `guide/interfaces-and-inheritance.mdx` type tests, `reference/agents.mdx`, `decisions/casts.mdx`) are not edited here (per the brief).
