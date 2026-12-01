# S1-01 · Primitive types, operators, conversions

| Field | Value |
|---|---|
| Stage / WP | S1.1 (plan) |
| Depends on | S0-06 |
| Route | drone |
| Spec | docs/spec/03-core-language.md#constraints, gokotlin-implementation-plan.md §2 (D1-D6) |

## Goal
Map Kotlin primitive types, arithmetic/comparison/bitwise operators and explicit conversions to their Go equivalents.

## Scope
- in: type map D1-D6 (`Int`→`int`, `Long`→`int64`, `Short`/`Byte`→`int16`/`int8`, `UInt`→`uint`, `Float`/`Double`, `Boolean`, `Char`→`rune`)
- in: `+ - * / %`, compare, `&& || !`, `shl shr ushr and or xor inv`, unary minus, `++`/`--`, compound assignment
- in: `toInt()`/`toLong()`/`toDouble()`/`toChar()`/`code` → Go conversions
- in: mixed-width literals (e.g. `1L`, `2.5f`) emitted with the right Go type
- out: string conversion/templates → S1-05; `toInt()` on String (parse) → S2-07; nullable primitives → S3-09; `kotlin.math` → S2-10

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/Operators.kt` (new) – binary/unary op → Go expr
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/TypeMapping.kt` (new or extended from S0-05) – primitive type map
- `stdlib/src/kotlin/Primitives.kt` (extend) – operator members, conversion functions marked intrinsic
- `tests/golden/primitives.kt` + `.out` + `.go` (new) – all primitive widths, ops, conversions
- `tests/golden/int_overflow.kt` + `.out` (new) – `Int` is 64-bit (D1), documents wraparound at 2^63

## Acceptance criteria
- [x] `val x: Long = a.toLong() * 2` → `x := int64(a) * 2`
- [x] `7 / 2` and `-7 % 3` print `3` and `-1` (Go truncation, same as Kotlin)
- [x] `Int.MAX_VALUE + 1` documented/tested as 64-bit behaviour (coordinate with S0-09 result)
- [x] `'a' + 1` and `c.code` compile to rune arithmetic/`int(c)`
- [x] Shifts: `1 shl 3` → `1 << 3`; `ushr` emits unsigned cast round trip
- [x] No residual stdlib operator call in `primitives.go`
- [x] `./gradlew goldenTest` green incl. new cases
- [x] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- D1: `Int` is Go `int` (64-bit); frontend constant folding may assume 32-bit, see S0-09 and Q5
- reuse candidate: `ConstEvaluationLowering`; check it does not fold with 32-bit semantics
- Go: no implicit numeric conversion, so mixed `Int + Long` is already explicit in Kotlin IR; emit casts only where IR has them
- Go: shift count must be unsigned or int (1.13+); `Int` count is fine
- `Double % ` → `math.Mod` (import tracking); `Char` comparison works on rune
- update `docs/dialect.md`: numeric widths, 64-bit `Int`, overflow behaviour

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: Stdlib `Primitives.kt` regenerated with the full Kotlin member matrix (every numeric type with every other, Kotlin result promotion, `inc/dec/unaryPlus/unaryMinus`, `and/or/xor/inv/shl/shr/ushr`, `toByte..toDouble`, `Int.toChar`, `Char.code/plus/minus/inc/dec`); `Number` gained `toByte/toShort/toFloat`. Backend: `TypeMapper` maps Byte/Short/Float/Char (+ unsigned names), `codegen/Operators.kt` turns primitive members into Go (operand conversion to the call's result type, `ushr` round trip, `math.Mod`, rune arithmetic, conversions), `Builtins` classifies primitive members, IrToGo prints `i++`/`i--`/`i += n` for the desugared IR, folds constant conversions with Kotlin semantics, maps `a.compareTo(b) < 0` (Char, mixed widths) to `a < b`, emits Char/Byte/Short/Float literals, and keeps `x := e` only where Go types `e` like Kotlin. Goldens primitives and int_overflow; unit tests in `ExpressionLoweringTest`; stdlib README mapping list and `docs/dialect.md` (S1 numbers section) updated.
- Deviations from ticket/spec (+ ADR link): `Int.MAX_VALUE + 1` is covered by the non-constant form `val big = 2147483647; big + 1` (-> 2147483648) and a runtime wrap at 2^63 in `int_overflow`; `MAX_VALUE`/`MIN_VALUE` themselves stay with S0-09d (note: `Char.code` is now in the stdlib and mapped, so S0-09d only needs the MIN/MAX constants). `UInt` -> `uint` is in the type map but the stdlib has no unsigned classes (Q40). `TypeMapping.kt` of the ticket is the existing `TypeMapper.kt`. Boolean `and`/`or` are only supported when the right operand has no effect. `Char` passed as `Any?` is a diagnostic (Q39).
- Findings / open questions added to docs/open-questions.md: Q37 (Go constant expressions do not wrap), Q38 (shift-count masking, Double->Int saturation), Q39 (float/Char printing), Q40 (unsigned types, Boolean and/or); Q30 marked resolved.
- Verification: `mise exec -- ./gradlew build` and `./gradlew check` green: goldenTest expr_if, expr_when, expr_order, primitives, int_overflow, fib, hello, debug fib, panic PASS, int64_semantics SKIP (unchanged); `:compiler:driver:test` incl. new `ExpressionLoweringTest` and the extended `LineCoverageTest`; generated `.go` files are gofmt clean and `go vet` clean (checked by the golden runner).
