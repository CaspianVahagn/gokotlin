# P-440 · `IntRange.first` / `last` (and `LongRange`, `CharRange`) have no Go mapping

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md (ranges); `stdlib/src/kotlin/ranges/` |

## Goal
`val r = 0 until n; r.first; r.last` (and `s.indices.last`, `(1..10 step 2).last`) compile, instead of `unsupported: call to kotlin.ranges.IntRange.<get-first> has no Go mapping`.

## Scope
- in: `first`, `last`, `step` (for progressions), `isEmpty()`, `count()` if missing, on `IntRange`, `LongRange`, `CharRange` and the progressions, when the range is a value (a `val r = a..b`, a parameter, a property), not only inside `for`. Check first how a range value is represented in Go today (dialect.md, `ForLoopsLowering`, the stdlib `ranges` sources) and follow that representation.
- `last` of a progression with a step is Kotlin's `getProgressionLastElement` (the last value actually reached), not the bound.
- out: new range types.

## Deliverables
- stdlib / lowering changes where range values are handled.
- Golden `range_first_last` (new): `until`, `..`, `downTo`, `step`, empty ranges, `indices`.
- `docs/dialect.md`: ranges section.

## Acceptance criteria
- [ ] The examples above compile and print what JVM Kotlin prints, including `(1..10 step 3).last == 10`, `(1..9 step 3).last == 7`, `(10 downTo 1 step 4).last == 2`, `(5 until 5).isEmpty()`.
- [ ] `./gradlew goldenTest` green; generated Go readable (no rt call where plain arithmetic does); Definition of Done.

## Notes
Found by the P-437 drone (2026-12-21): `unsupported: call to kotlin.ranges.IntRange.<get-first> has no Go mapping`.

## Drone findings (2026-12-21, escalated, not implemented)
- Range values have no Go representation: `stdlib/src/kotlin/ranges/Ranges.kt` says "No Go type is generated for them", `docs/dialect.md` (Strings/Ranges "Differences") says `val r = 1..5`, `for (i in r)` and `r.first` are unsupported. `ForLoopsLowering` only handles ranges that sit in a `for`, a `RangeContainsLowering` handles `in`, and P-123 / P-146 read bounds of a range literal at the call.
- Reproduced: `val r = 0 until n; r.first` -> `unsupported: call to kotlin.ranges.IntRange.<get-first> has no Go mapping`. `isEmpty()` is not in the stdlib at all (`Unresolved reference 'isEmpty' on receiver of type 'IntRange'`).
- Why it is not drone work: `first`, `last`, `step`, `isEmpty` need the bounds of the range. An inline getter cannot read them (the range is no object, the stdlib shells have no fields). Supporting a value needs either a new lowering that reads the bounds at the call (like P-146, per use site, and it does not cover `val r`, a parameter or a property) or a real Go representation for a range value (a struct type in `rt`, plus the ForLoops and Collection fusion paths that rely on "no object"). That is a design decision for the owner / an ADR.
- Stopped per the brief. No files changed for P-440.

## Owner decision (2026-12-21)
Local vals only: `r.first`, `r.last`, `r.step`, `r.isEmpty()` (and `count()` if cheap) on a local `val r` initialised with a range or progression expression (`a..b`, `a until b`, `a downTo b`, `... step s`, `s.indices`, also `LongRange` / `CharRange`) are rewritten at the call site to the bound expressions (evaluated once, into temporaries where the bounds are not trivially pure), so plain Go arithmetic is emitted. Ranges stay without a Go representation. A range that is a parameter, property, `var`, return value or captured in a lambda keeps a clear `GoktDiagnostic` that names the supported form. Route: major. The acceptance criteria above apply to the local-val form; dialect.md "Differences" is updated accordingly.

## Completion note (2026-12-21)
- Summary: new lowering `RangeValueLowering` (`compiler/backend/.../lower/RangeValueLowering.kt`), placed after `LocalClassLowering`, before the user inliner (`Phases.kt`). A local `val r` initialised with a range expression of `Int`, `Long` or `Char` (`a..b`, `until`, `..<`, `downTo`, `step <constant>`, `reversed()`, `xs.indices` / `s.indices`) whose every read is `r.first`, `r.last`, `r.step`, `r.isEmpty()`, `r.count()` or `for (i in r)` (also inside a lambda or local function) is replaced by the evaluation of its bounds at its own place, in Kotlin's order. A bound that is a constant, a `val` / parameter read, `+ - *` of those, or the `size` of an array / `length` of a string that is such a read stays an expression that each read repeats. Every other bound (a call, a `var`, a list's `size`) goes into a temporary. Each read becomes the bound arithmetic: `val r = 0 until n; r.last` is `n - 1` and `r.isEmpty()` is `0 >= n`; constants fold (`(1..9 step 3).last` is `7`). `for (i in r)` gets the range expression rebuilt over the same bounds (`for i := _t2; i <= _t3; i++`), and ForLoopsLowering makes it the counting loop as before. The same rewrite applies to a range written at the call (`(10 downTo 1 step 4).last`, `s.indices.last`, `(5 until 5).isEmpty()`), as a value block when a bound needs a temporary. `count()` of such a range stays the stdlib's inlined loop (unchanged). The range-shape recogniser moved from ForLoopsLowering into the shared `RangeShapes.kt` (`progression`, `indicesOf`, `minusOne`; the for-loop messages are unchanged).
- A bound that no read needs is still evaluated (`val r = 0 until f(); r.first` emits `f()`). The temporaries are made before the inliner, so `InlinedConstantConditions` can drop the only read of one (an `if (flag)` in an inline function called with `false`). They carry a marker name until `RangeBoundTemps`, a new small pass right after `InlinedConstantConditions`. That pass turns an unread one into its initializer as a statement (dropped when pure) and renames them all to `_t`. Without it Go would refuse the unused `_t<n>`, which S1-11 never handles (it was reproduced first, then fixed; covered in `range_value_scopes`).
- Semantics, checked against Kotlin's `IntProgression` / `getProgressionLastElement` sources (no kotlinc installed):
  - `first` is the first bound. `last` is the second bound, minus 1 for `until`.
  - With a step, `last` is `getProgressionLastElement(first, last, ±step)` = `end - differenceModulo(end, start, step)` for step > 0 when start < end, and `end + differenceModulo(start, end, -step)` for step < 0 when start > end, else `end`. Worked examples:
    - `(1..10 step 3)`: 10 - ((10-1) mod 3) = 10.
    - `(1..9 step 3)`: 9 - (8 mod 3) = 7.
    - `(10 downTo 1 step 4)`: 1 + ((10-1) mod 4) = 2.
    - `(0 until 10 step 3)`: inner range 0..9, so 9 - (9 mod 3) = 9.
  - Constants fold in the compiler with Kotlin's remainder-apart algorithm (`progressionLast`). Otherwise the backend emits `rt.ProgressionLast(first, last, step)`, generic over int / int64 / rune and using the same algorithm, so `last - first` never overflows (`(Long.MIN_VALUE..Long.MAX_VALUE step 2).last == Long.MAX_VALUE - 1`). The Long overload is `rt.ProgressionLast[int64](...)`: with constant-expression bounds Go would infer `int` (reproduced as a vet failure, fixed).
  - `step` is the constant, negative for `downTo` / reversed.
  - `isEmpty()` is `first > last`, `first >= b` for `until` (compares with `b` itself, no `b - 1`), and `first < last` for `downTo`. Emptiness is unaffected by the step.
  - `count()` is a constant (exact, BigInteger) or `rt.RangeLen(first, last, step)` (RangeLen now also takes rune).
  - An empty range keeps its bounds (`(5..1).last` is 1; `1 downTo 5` has first 1 and last 5). `a until <constant minimum>` is Kotlin's `EMPTY` `1..0`. `Int.MIN_VALUE` is `Long`'s under D1, and a constant `Int` beyond 32 bits is a Long-kind constant of type `Int`, as the bridge makes them.
  - Step <= 0 or a non-constant step is a compile-time diagnostic, as in `for` loops; Kotlin would throw `IllegalArgumentException` at run time.
- Stdlib: `isEmpty()` on the progression shells (`Ranges.kt`); `rangeLen(Char, Char, Int)` and `progressionLast` (Int / Long / Char) intrinsics (`RangeCollections.kt`). rt: `RangeLen` accepts `~int32`, new `ProgressionLast`, table tests incl. the 64-bit limits.
- Diagnostics (`.kt:line:col`, nothing half-rewritten):
  - `first` / `last` / `step` / `isEmpty()` / `count()` of a parameter, `var`, property, call result or unsigned range: ``unsupported: `last` of the parameter `r`: a range is no Go value (supported: ...; P-440)``.
  - A local range `val` that is also read another way (passed on, printed, `x in r`, `r.map { }`) is not rewritten at all. When it also has a `first` / `last` / ... read, its unsupported read is reported (``the range `used` used as a value ...``). Without such a read it keeps exactly its earlier diagnostics (`range_variable_collection_unsupported`, `array_slice_range_unsupported`, new `range_value_for_unsupported` unchanged).
  - A non-constant step of a range value: `non-constant step of a range value (...)`.
- Deviations:
  - (1) Reads of the `val` inside a lambda or local function are supported. The owner decision lists "captured in a lambda" as unsupported, but only the bound values are captured, never a range; `xs.forEach { r.last }` is the common shape. A lambda that captures `r` as a value is still rejected.
  - (2) The form written at the call (`(1..9 step 3).last`, `s.indices.last`) is supported too: the ticket's goal and acceptance examples are written that way, and it is the same code path.
  - (3) Unsigned ranges are not covered (diagnostic).
- Findings: Q1125 (an `until` bound that is a variable holding the minimum of its type: `last` wraps where Kotlin has `1..0`; also in ForLoopsLowering's `reversed()`), Q1126 (`x in r`, `r.map { }`, `a.slice(r)` of a local range `val` could take the same rebuilt range; not widened).
- Goldens (new):
  - `range_first_last`: every acceptance example, `until` / `..` / `downTo` / `step`, empty ranges, `indices` of a string and of a list (size read once), `reversed()`, bounds with side effects (once, in order), a `var` bound, Long / Char, lambda / local function, a range read in another range's bound, a val in a loop, `for` over the same val.
  - `range_value_scopes`: top-level and class property initialisers, an `init` block, a `do`/`while` whose condition reads the body's val, a user inline function, the Q44 overflow guard over a val, a `when` subject, Long `downTo` with a variable bound, constant-expression Long bounds, an inlined constant branch.
  - `range_value_unsupported`: diagnostics.
  - `range_value_for_unsupported`: a `for` over a val that is also used as a value keeps the P-123 diagnostic.
  - Unit test `RangeValueFoldTest`: the folding equals walking every progression with start / end in -12..12 and step ±1..6, plus the 64-bit limits.
- Docs: `docs/dialect.md` (Loops and ranges: new "Range values (P-440)" bullet, "Differences" rewritten; unsigned ranges note). Docs site sources `guide/control-flow.mdx`, `reference/not-supported.md`, `reference/agents.mdx` updated; `pnpm run publish` not run (per brief).
- Verification:
  - `(cd rt && go vet ./... && go test ./...)`: pass.
  - `./gradlew goldenTest -Pcase=<case>` for the four new cases and `range_variable_collection_unsupported`, `array_slice_range_unsupported`, `loops`, `loops_bounds_once`, `list_factory_and_range_map`, `range_overflow`, `string_indices_trim_predicate`, `collection_fusion`: pass.
  - `./gradlew :compiler:backend:test --tests RangeValueFoldTest`: pass.
  - Full `./gradlew goldenTest`: 711 passed, 0 failed, 0 skipped.
  - `./gradlew :compiler:backend:test`: 43 tests, 0 failures.
  - `./gradlew :compiler:driver:test`: 294 tests, 2 skipped (pre-existing), 0 failures.
