# S0-09: `Int` = 64-bit vs frontend constant folding

Date 2026-12-01. Kotlin 2.4.21 embedded compiler through the real bridge. Probe files live in `/tmp/p09/` (not committed); command:
`mise exec -- ./gradlew -q :compiler:driver:irDump -Pfiles=/tmp/p09/a.kt`. "Go result" was computed with `go run` (Go 1.27, `int` = 64-bit). Intended results come from D1 (`Int` = Go `int`, 64-bit, wraps at 2^63).

## Findings table

| # | Expression | Frontend / IR result (observed IR line) | Go result with `int` | Intended (D1) | OK? |
|---|---|---|---|---|---|
| 1 | `const val K = 2147483647 + 1` | folded in FIR: `CONST Int type=kotlin.Int value=-2147483648` | `2147483648` | `2147483648` | WRONG |
| 2 | `const val K2 = K - 1` (chain) | `CONST Int ... value=2147483647` (K already wrapped, so the chain is wrong by luck only: -2^31 - 1 wraps back) | `2147483647` | `2147483647` | right by accident; `K2 = K + 1` would be wrong |
| 3 | `val a = 2147483647 + 1` (non-const) | not folded: `CALL 'public final fun plus ...' origin=PLUS` with `CONST Int value=2147483647`, `CONST Int value=1` | `2147483648` | `2147483648` | ok |
| 4 | `const val SH = 1 shl 40` | `CONST Int value=256` (JVM shift count masked: 40 and 31 = 8) | `1099511627776` | `1099511627776` | WRONG |
| 5 | `const val SH31 = 1 shl 31` | `CONST Int value=-2147483648` | `2147483648` | `2147483648` | WRONG |
| 6 | `val b = 1 shl 40` (non-const) | `CALL 'public final fun shl (other: kotlin.Int)' ... ARG other: CONST Int value=40` | `1099511627776` | `1099511627776` | ok |
| 7 | `const val MUL = 100000 * 100000` | `CONST Int value=1410065408` | `10000000000` | `10000000000` | WRONG |
| 8 | `val h = 100000 * 100000` | `CALL 'public final fun times ...' origin=MUL` | `10000000000` | `10000000000` | ok |
| 9 | `val c = 3_000_000_000` (no type) | `VAR name:c type:kotlin.Long`, `CONST Long value=3000000000` (standard Kotlin literal typing: too big for Int means Long) | Go would infer `int`; backend must emit `int64` | Long (unchanged Kotlin rule) | ok, but emit `int64` |
| 10 | `val a: Int = 3_000_000_000`, `const val BIG: Int = ...`, `f(4294967296)` for `f(Int)` | frontend error `Initializer type mismatch: expected 'Int', actual 'Long'` (also `Argument type mismatch: actual type is 'Long', but 'Int' was expected`) | n/a | dialect question, see Q-rows: keep the error | ok (rejected) |
| 11 | `val i = -2147483648` | `CONST Int value=-2147483648` (unary minus on literal folded by the parser, stays Int) | `-2147483648` | same | ok |
| 12 | `val j = 2147483648`, `0xFFFFFFFF` | `CONST Long value=2147483648`, `CONST Long value=4294967295` | n/a | Long | ok |
| 13 | `Int.MAX_VALUE` | `Unresolved reference 'MAX_VALUE'`: our stub `Int` (`stdlib/src/kotlin/Primitives.kt`) has no companion and no constants. Real Kotlin defines `const val MAX_VALUE: Int = 2147483647`, which cannot be written here, because a literal above 2^31-1 is typed Long (row 10) | `math.MaxInt` = 9223372036854775807 | `9223372036854775807` | MISSING, needs `@GoBuiltin`/intrinsic or a backend special case |
| 14 | `Int.MAX_VALUE + 1` | cannot be probed (row 13); once defined as an intrinsic it is a plain `CALL plus` | wraps to `-9223372036854775808` (checked with `go run`: `m := 9223372036854775807; m++`) | `-9223372036854775808` | depends on 13 |
| 15 | `3000000000L.toInt()` (non-const) | `CALL 'public open fun toInt ()' declared in kotlin.Long` on `CONST Long value=3000000000` | `int(l)` = `3000000000` (`int(int32(l))` would be `-1294967296`) | `3000000000` (Long to Int is lossless under D1) | ok if lowered to `int(x)` |
| 16 | `const val LI = 3000000000L.toInt()` | `CONST Int value=-1294967296` | `3000000000` | `3000000000` | WRONG |
| 17 | `'A'.code` | `Unresolved reference 'code' on receiver of type 'Char'`: missing in our stub stdlib. Semantically 65 with no width issue (Char = Go `rune`, `int(r)`) | `int('A')` = 65 | 65 | MISSING (stdlib gap, not a folding issue) |
| 18 | `const val S = "v=$K"` (string template of const) | `CONST String value="v=-2147483648"` (const folded into the string) | `"v=2147483648"` | `v=2147483648` | WRONG |
| 19 | `"x${2147483647 + 1}"` (non-const) | `STRING_CONCATENATION` of `CONST String "x"` and `CALL plus ...` | `x2147483648` | same | ok |
| 20 | `when (a) { 2147483647 + 1 -> ... }` (subject, branch constant) | `EQEQ(GET_VAR tmp0_subject, CALL plus(CONST 2147483647, CONST 1))`: branch condition is not folded | match on 2147483648 | same | ok |
| 21 | `@An(2147483647 + 1) fun annotated()` | `annotations: An(v = -2147483648)` (folded by `evaluateAnnotationArguments`) | n/a at runtime (annotations are not emitted in the POC) | `2147483648` | WRONG but only visible to annotation consumers; backend ignores annotations |
| 22 | `fun dflt(x: Int = 2147483647 + 1)` (default value) | `EXPRESSION_BODY CALL plus ...` (not folded) | `2147483648` | same | ok (the Q21 text says defaults are folded: observed otherwise for plain expressions) |
| 23 | IR `ConstEvaluationLowering` (`backend.common`) | not run by our pipeline (no reference under `compiler/`). Its mode is `EvaluationMode.OnlyIntrinsicConst`: it only folds calls to functions annotated `@IntrinsicConstEvaluation`; our stub stdlib has no such annotation, so it would fold nothing. Its interpreter runs on the JVM and is assumed (source of `ir.interpreter` not inspected) to use JVM `Int` arithmetic, i.e. 32-bit | n/a | do not run it | ok, add a tripwire |

Summary: the problem is confined to **frontend-folded constants**: `const val` initializers (and anything that references them, such as string templates and later `const` chains), annotation arguments. Everything else (locals, top-level non-const `val`, default values, `when` conditions, shifts, `toInt()`) stays as ordinary IR calls that the backend lowers to Go operators with 64-bit semantics.

## Where the information lives (checked in Kotlin v2.4.21 sources)

- `FirConstantEvaluationBodyResolveTransformer.transformProperty` does `property.evaluatedInitializer = FirExpressionEvaluator.evaluatePropertyInitializer(...)`. The result is stored in a **separate** field: the original FIR `initializer` expression is still present. So the information for a 64-bit re-evaluation survives for `const val`.
- Annotation arguments: `evaluateAndReplaceArgumentMapping` replaces the argument mapping with evaluated values (the original `argumentList` stays on the call).
- fir2ir emits the evaluated result as an `IrConst`; the original expression is not in IR. After fir2ir (what the backend sees), `const val K` is a bare `CONST Int value=-2147483648`, so a backend-only fix cannot recover the intended value. The fix must be at FIR level or in the bridge, before or while converting to IR.
- `IrConst` factories take a Kotlin `Int` for `IrConstKind.Int`, so even a corrected value 2147483648 cannot be a plain Int-kind constant: it needs `IrConstKind.Long` with an `Int` type, or the backend must accept a `Long` payload for Int-typed consts.
- No evaluator flag exists (ADR 0001, Q21).

## Recommendation: keep D1, with four mitigations

Fallback `Int = int32` costs far more: every `len()`, `cap()`, index, `range` counter, `time.Duration`/`strconv` call and most Go library `int` parameters would need a conversion at each boundary (the reason D1 exists), and it makes the 32-bit wrap semantics visible to Go code. The 64-bit break points found are a handful of compile-time-constant spots, all fixable in the bridge. No ADR is needed (D1 stands).

Mitigations (follow-up tickets, all in `tickets/tbd/`):

1. **S0-09b guard (cheap, do first)**: bridge/FIR check that makes a 32-bit-folded constant impossible to miss: an error diagnostic when a `const val` Int expression or Int annotation argument overflows 32 bits (value differs between 32-bit and 64-bit evaluation, including `shl` with count >= 32). Small, safe, removes silent miscompiles until 2 lands.
2. **S0-09a re-evaluation**: after FIR resolution, the bridge re-evaluates `const val` Int/Short/Byte-typed initializers (and Int annotation arguments, low priority) from the original FIR expression with a 64-bit mini evaluator (literals, unary minus, `+ - * / %`, `shl shr and or xor inv`, references to other const vals, `Long.toInt()`, `Char.code`, string templates) and overwrites the IR constant. Estimated 250 to 400 lines of Kotlin in `compiler/frontend-bridge`; fall back to the guard of 1 for anything the mini evaluator does not know.
3. **S0-09c policy**: never run `ConstEvaluationLowering`/`runConstOptimizations`, never put `@IntrinsicConstEvaluation` on stub stdlib declarations; add a `checkStdlib` tripwire and a note in the Phases docs. Also: a backend `IrConst` reader for kind Int must tolerate a `Long` payload (see above) and `IrConst` Long without explicit type must be emitted as `int64(...)`/typed (row 9, Q30).
4. **S0-09d stdlib**: `Int.MAX_VALUE`/`MIN_VALUE` (and the other primitives' constants), `Char.code`, both as backend intrinsics (`math.MaxInt`, `math.MinInt`, `int(r)`), because the Kotlin way (`const val MAX_VALUE: Int = 2147483647`) is wrong under D1 and a 64-bit literal cannot be written. Also decide the dialect message for rows 10 (see Q-rows).

Open dialect question (new Q-rows): should an Int literal above 2^31-1 be accepted (typed Int under D1)? Observed: Kotlin types it as Long and rejects `val x: Int = 3_000_000_000`. Keeping that is the recommendation: no frontend change, no ambiguity in overload resolution (`f(Int)` vs `f(Long)`), cost to users is writing `.toInt()` (lossless under D1).
