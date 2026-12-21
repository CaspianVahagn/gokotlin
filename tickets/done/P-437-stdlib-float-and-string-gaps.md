# P-437 · Stdlib gaps from eva: `abs(Float)` and Float math overloads, `String.toFloat()`, `String.indices`, `trim { }`, `lastIndexOf(Char, startIndex)`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings) |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md (stdlib tables); `stdlib/src/kotlin/math/Math.kt`, `stdlib/src/kotlin/text/Strings.kt` |

## Goal
Close the stdlib gaps the eva-ui-task-manager app hit (EV-015, EV-017, EV-019 in `~/development/gokotlin/eva-ui-task-manager/docs/gokotlin-findings.md`), so the app's workarounds can go.

## Scope
- in:
  - EV-015: `kotlin.math.abs(x: Float): Float`, plus the other `Float` overloads JVM Kotlin has in `kotlin.math` that are missing (at least `sign`, `sqrt`, `min`/`max`, `floor`/`ceil`/`round`, `pow` if their `Double` forms exist). Write them as `inline` Kotlin first, or as `float32(math.X(float64(x)))` intrinsics.
  - EV-019: `String.toFloat()` and `String.toFloatOrNull()` (`strconv.ParseFloat(s, 32)`), with the same error and `null` behaviour as `toDouble` / `toDoubleOrNull`.
  - EV-017:
    - `val CharSequence.indices` / `String.indices`: an `IntRange`, so `for (i in s.indices)` is the plain index loop in Go;
    - `String.trim(predicate: (Char) -> Boolean)`, plus `trimStart { }` and `trimEnd { }` if missing;
    - `String.lastIndexOf(char: Char, startIndex: Int)` and `indexOf(char, startIndex)` if missing.
  - EV-017 diagnostic: `s.trim { ... }` currently resolves to `trim(vararg chars)` and reports "Passing value as a vararg is allowed only inside a parenthesized argument list". With the predicate overload this goes away. Add a golden case that compiles.
- out: `kotlin.test` assertions (P-438); slice conversions (EV-018 is already fixed by P-429 in 0.16.0, `[]int32` via `rt.ConvertNums`).

## Deliverables
- `stdlib/src/kotlin/math/Math.kt`: the Float overloads.
- `stdlib/src/kotlin/text/Strings.kt` (and `rt/strutil` if an intrinsic needs a helper): `toFloat`, `toFloatOrNull`, `indices`, `trim { }`, `lastIndexOf(Char, Int)`.
- Golden cases (new): `stdlib_float_math`, `string_to_float`, `string_indices_trim_predicate`.
- `docs/dialect.md` plus the docs site stdlib pages: list the new members.

## Acceptance criteria
- [ ] The repros of EV-015, EV-017 and EV-019 compile and print what JVM Kotlin prints (run both and compare).
- [ ] `for (i in s.indices)` emits an index loop over `len(s)` bytes as the existing `String` index rules define (check against `s[i]` and `length` in dialect.md; if `length` counts code points, `indices` must match it).
- [ ] `"1e40".toFloat()` follows Kotlin (Infinity); `"x".toFloatOrNull()` is `null`; `"x".toFloat()` throws `NumberFormatException`.
- [ ] `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.

## Notes
- Source: eva-ui-task-manager findings EV-015 (T-04), EV-017 and EV-019 (memory and redraw pass, 2026-12-21). Workaround sites are tagged `// EV-0xx` in that repo.
- Check the `String` length and index semantics in dialect.md before writing `indices`.

## Completion note
- Date: 2026-12-21
- Summary: `kotlin.math` `Float` overloads (`abs`, `sqrt`, `floor`, `ceil`, `round`, `sign`, `min`, `max`, `pow(Float)`, `pow(Int)`, `sin`, `cos`, `tan`, `atan2`, `ln`, `log10`, `exp`, `hypot`) in `stdlib/src/kotlin/math/Math.kt` (`float32(math.X(float64(x)))` intrinsics, inline `sign`, Go builtins `min` / `max`). `String.toFloat()` / `toFloatOrNull()` over `rt/strutil.ParseFloat32` / `ParseFloat32OrNil` (`strconv.ParseFloat(s, 32)`; a range error gives Infinity as Kotlin does). `String.indices` (`0..length - 1`, bytes, D7). `trim`, `trimStart`, `trimEnd` with a `(Char) -> Boolean` predicate (inline loops in `Strings.kt`). `String.lastIndexOf(char, startIndex)` over `rt/strutil.LastIndexFrom`. The for-loop lowering (`compiler/backend/.../ForLoopsLowering.kt`, `indicesOf`) reads `length` for a `String` receiver, so `for (i in s.indices)` is `for i := 0; i < len(s); i++`.
- Deviations from ticket/spec: the Float overloads cover every `kotlin.math` function with a Double form (not only the listed ones). `ParseFloat32` / `LastIndexFrom` names chosen to match `ParseFloat` / `IndexFrom`. Left as they are, outside this ticket: `String.toDouble()` of `"1e40"` still throws (the Double helper treats the range error as bad input; Kotlin gives Infinity), and `IntRange.first` / `last` have no Go mapping.
- Findings / open questions added to docs/open-questions.md: none; the `toDouble("1e40")` finding is in the drone report for the sentinel to file.
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=stdlib_float_math`, `string_to_float`, `string_indices_trim_predicate` -> pass; `(cd rt && gofmt -l strutil && go vet ./strutil && go test ./strutil)` -> pass. Expected outputs checked line by line against JVM Kotlin semantics (no `kotlinc` on this machine, reasoned from the Kotlin docs). Full `goldenTest`: see the drone report.
