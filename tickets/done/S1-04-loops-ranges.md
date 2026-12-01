# S1-04 · Loops, ranges, `repeat`, labeled break/continue

| Field | Value |
|---|---|
| Stage / WP | S1.4 (plan) |
| Depends on | S1-01 |
| Route | scout |
| Spec | docs/spec/03-core-language.md#loops--ranges-s1-04 |

## Goal
Lower `while`, `do-while`, `for` over ranges/progressions/collections, `repeat`, and labeled `break`/`continue` to classic Go `for` loops.

## Scope
- in: `a..b`, `a until b`, `a..<b`, `b downTo a`, `step s`, `reversed()` on ranges
- in: `for (x in list/array/string)`, `for ((i, x) in list.withIndex())`, `indices`, `for ((k, v) in map)`
- in: `repeat(n) {}` (inline), `do { } while`, labels `outer@` → Go labels
- in: range bounds and `step` evaluated once (temporary unless constant/local)
- out: `forEach`/`forEachIndexed` and other inline HOFs → S2-04; iterator-protocol `operator iterator()` → S3-11; `Chan` iteration → S5-06
- out: `LongRange`/`CharRange` beyond basic `Int`, `Long`, `Char`: Char/Long included only if trivial, otherwise follow-up finding

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/ForLoopsLowering.kt` (new) – adapts `loops/ForLoopsLowering` output to Go loops
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/RepeatLowering.kt` (new) – only if `repeat` inlining (S2-01) is not yet available; otherwise stdlib `repeat`
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/LoopCodegen.kt` (new) – labels, `for` forms
- `stdlib/src/kotlin/ranges/Ranges.kt` (new) – `IntRange`, `IntProgression`, `downTo`/`until`/`step` for the frontend
- `tests/golden/loops.kt` + `.out` + `.go` (new)
- `tests/golden/loops_labels.kt` + `.out` (new)
- `tests/golden/loops_bounds_once.kt` + `.out` (new) – bound with side effect evaluated once

## Acceptance criteria
- [ ] `for (i in 0 until n)` → `for i := 0; i < n; i++`
- [ ] `for (i in 10 downTo 0 step 2)` → `for i := 10; i >= 0; i -= 2`
- [ ] `for (x in xs)` → `for _, x := range xs`; `withIndex` → `for i, x := range xs`
- [ ] `repeat(3) { println(it) }` → `for it := 0; it < 3; it++`; no closure allocated
- [ ] `break@outer` / `continue@outer` → Go labels, only emitted when used (Go: unused label is an error)
- [ ] `for (i in 0..n)` with `n = f()` calls `f` once
- [ ] No `IntRange` object or iterator in output
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: `loops/ForLoopsLowering`, `RangeContainsLowering` (`x in a..b` → comparisons; shared with S1-03)
- pitfall: Go 1.22+ per-iteration loop vars; closures capturing `i` see per-iteration copies, which matches Kotlin `for (i in ..)` semantics; `var` loop mutation inside body does not affect Go-per-iteration copy differently since Kotlin loop var is `val`
- pitfall: `until`/`downTo` with `Int.MIN/MAX` overflow on 64-bit; guard empty ranges (`a > b`)
- pitfall: unused loop var `i` is allowed in Go (loop vars count as used), but `_, x := range` needed to drop index
- pitfall: `step` negative or zero must throw (S4) ; POC: constant steps only, else finding
- iterate map → `for k, v := range m` (order unspecified, D14)
- dialect.md: range iteration order of maps, labels

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `ForLoopsLowering` (`lower/ForLoopsLowering.kt`) turns `for (i in a..b | a until b | a..<b | b downTo a)`, each with `step <constant>` and `reversed()` (step 1), over `Int`, `Long` and `Char` into a counting `while` marked `GoktOrigins.RANGE_FOR` (induction variable, comparison condition, step statement last in the body); `IrToGo` prints `for i := a; i <cmp> b; i++ / i += s / i -= s` (step statement = Go post statement, so `continue` steps). Bounds are evaluated once in Kotlin's order (temporaries only when needed). `do { } while (c)` -> `for { body; if !c { break } }`, labeled `break`/`continue` -> Go labels (`codegen/Labels.kt`, emitted only when used, repeated Kotlin labels numbered). Stdlib: `stdlib/src/kotlin/ranges/Ranges.kt` (bodyless `IntRange`, `IntProgression`, `LongRange`, `CharRange`, `until`/`downTo`/`step`/`reversed`), `rangeTo`/`rangeUntil` on `Int`/`Long`/`Char`, `next`/`hasNext` on `IntIterator`/`LongIterator`/`CharIterator`. Goldens `loops`, `loops_labels`, `loops_bounds_once`.
- Deviations from ticket/spec (+ ADR link): backend.common `loops/ForLoopsLowering` was evaluated and not used (needs the real progression classes, produces hidden-induction `while`s; Q45), a focused lowering replaces it, so `LoopCodegen.kt` was not created (loop printing lives in `IrToGo`). Moved: `repeat(n) { }` -> S2-01 (needs the inliner; scope line added), `for (x in xs)` / `withIndex` / `indices` / map iteration -> S2-03 (no List/Array/Map mapping yet; scope line added; the lowering reports them as unsupported). Non-constant or non-positive `step` is a diagnostic; `continue` in do-while is a diagnostic (Q42); `RangeContainsLowering` (shared with S1-03) was reused. Unrecognised ranges (`val r = 1..3`, `for (i in r)`) are unsupported (Q45).
- Findings / open questions added to docs/open-questions.md: Q42, Q44, Q45
- Verification: `./gradlew build` -> pass; `./gradlew check` -> 15 passed, 1 skipped; `gofmt -l`, `go vet` on the new goldens -> clean; LineCoverageTest covers the new cases.
