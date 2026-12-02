# P-12 · String and numeric semantics

| Field | Value |
|---|---|
| Stage / WP | S1 / S2 (plan) |
| Depends on | R-01 |
| Route | drone |
| Spec | docs/open-questions.md (Q37 Q38 Q39 Q44 Q50 Q51 Q75 Q77 Q80 Q81 Q104) |

## Goal
Align remaining behaviour with Kotlin: shift-count masking, `Long` range end, `const val` references, `s[i]` as `Char`, CRLF `lines()`, vararg copies, annotation and constant folding edges.

## Completion note (part 1)
- Date: 2026-12-02
- Summary: part 1 of P-12, everything except `s[i]` as `Char` (Q80, Q104: changes D7, waits for an owner decision, both rows stay open and the ticket stays in `tbd/`).
  - Q37: constant `x / 0.0` is `math.Inf` / `math.NaN` (`Operators.divByConstZero`); constant integer `/ 0`, `% 0` is `n / rt.ZeroDivisor()` and throws `ArithmeticException`; float arithmetic on two literals that Go's exact constant evaluation computes differently or that overflows (`0.1 + 0.2`, `1e308 * 10`) is folded with IEEE semantics (`Operators.foldFloat`).
  - Q38: shift counts are masked to 63 (`shiftCount`; constant 0..63 plain, other constants masked at compile time); `Double.toInt()` / `toLong()` are `rt.DoubleToInt` / `rt.DoubleToLong` (saturation, NaN is 0; `rt/numeric.go`).
  - Q39: already correct (`rt.ToString`), pinned by a golden; stale dialect.md sentence fixed.
  - Q44: `ForLoopsLowering.overflowGuard` + `GoktOrigins.RANGE_FOR_GUARDED` / `RANGE_NEXT`, printed by `IrToGo.rangeFor` as `for i, _t1 := a, a <= b; _t1; i, _t1 = i+s, i <= b-s`; only for a constant end within one step of the type's limit, every other loop is unchanged.
  - Q50: not done (fir2ir leaves only an `IrConst`; a value -> const reverse lookup is ambiguous). Q75, Q77: left, reasons in the rows.
  - Q51: `f(*arr)` is `f(slices.Clone(arr)...)` when the callee of the program does more than read its vararg (`IrToGo.mayWriteVararg`); read-only callees keep `f(arr...)`.
  - Q81: `strutil.Lines`, `Trim` / `TrimStart` / `TrimEnd` / `IsBlank` / `IsNotBlank` with `IsWhitespace` (Kotlin's set), `PadStart` / `PadEnd` by code points; stdlib `Strings.kt` points at them.
- New golden cases: `numeric_edges`, `range_overflow`, `vararg_spread_copy`, `string_whitespace`. Existing goldens whose `.go` changed (intended): `primitives` (masked shift `int64(1) << (x & 63)`, `rt.DoubleToInt(d)`), `strings` (`strutil.Trim*`, `strutil.Lines`, `strutil.IsBlank`; the `unicode` import is gone), `set_operations` (`strutil.IsBlank` / `IsNotBlank`). No `.out` changed.
- Deviations from ticket/spec (+ ADR link): none (no ADR). `docs/dialect.md` updated (shifts, `toInt`/`toLong`, constant division, float constants, range overflow, vararg copy, string whitespace/lines/pad, boxed floats).
- Findings / open questions added to docs/open-questions.md: Q209 (leftovers of Q37 / Q38 / Q44); Q37 Q38 Q39 Q44 Q50 Q51 Q75 Q77 Q81 dispositioned in their rows; Q80 and Q104 untouched.
- Verification: see the scout report (golden suite, `:cli:test`, `e2eTest`, `rt` gofmt / vet / test).

## Completion note (part 2)
- Date: 2026-12-02
- Summary: Q80 and Q104 after the owner decision on D7 (ADR-0020): `String.get` returns `Char` via `strutil.CharAt(s, i)` (ASCII fast path, `utf8.DecodeRuneInString`, continuation byte U+FFFD, out of range is the existing Go index panic mapped to `IndexOutOfBoundsException`); `stdlib/src/kotlin/String.kt`, `rt/strutil` (table-driven `TestCharAt`). Golden `string_index_char` (ASCII, start byte, continuation byte, `when`, `.code`, extension, caught out-of-range index). Changed golden: `strings_utf8` (`.go` and `.out`: `104`, `-61` became `h`, `é`). Also: the guarded loop's first test of two integer constants is `true` / `false` instead of the constant comparison (`IrToGo.constantTest`).
- Deviations from ticket/spec (+ ADR link): D7 text changed, ADR-0020; plan D7 row and `docs/dialect.md` updated.
- Findings / open questions: Q80 and Q104 resolved; Q209 no longer mentions them.
- Verification: `./gradlew check :cli:test e2eTest` green; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` green.
