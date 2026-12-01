# S1-03 · `when` → switch / if-chain / type switch skeleton

| Field | Value |
|---|---|
| Stage / WP | S1.3 (plan) |
| Depends on | S1-02 |
| Route | drone |
| Spec | docs/spec/03-core-language.md#when-s1-03 |

## Goal
Emit idiomatic Go `switch` / `if` chains for `when` with and without subject, ranges, `in`, and `else`.

## Scope
- in: subject-less `when` → `if/else if`; constant-equality subject → `switch subj { case a, b: }`
- in: `in a..b`, `in collection`, `!in` branches → comparison chain / contains; mixed → `_tS := subj` + chain
- in: `is` branches as skeleton only (`switch v := subj.(type)` when every branch is `is`)
- in: `else`; `when` as expression via S1-02 temporaries
- out: enum `when` → S3-04; sealed exhaustiveness → S3-07; smart-cast semantics of bindings → S3-08
- out: `when (val x = f())` binding is in scope here only for simple values; `is`-binding in guards out

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/WhenLowering.kt` (new) – selects switch/if/type-switch strategy
- `tests/golden/when_basic.kt` + `.out` + `.go` (new) – covers each strategy
- `tests/golden/when_subjectless.kt` + `.out` (new)

## Acceptance criteria
- [ ] `when (x) { 1, 2 -> a(); 3 -> b(); else -> c() }` → `switch x { case 1, 2: ...; case 3: ...; default: ... }`
- [ ] `when { x < 0 -> ..; x == 0 -> ..; else -> .. }` → `if / else if / else`
- [ ] `when (x) { in 1..5 -> ..; else -> .. }` → `if x >= 1 && x <= 5` (subject evaluated once)
- [ ] Subject with side effects evaluated exactly once (temporary `_tS`)
- [ ] No Go fallthrough surprises: branches never rely on it; `break` inside a `when` within a loop still targets the loop (use label when needed)
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: `EnumWhenLowering` (backend.common) for enum case; not for this ticket
- pitfall: Go `break` inside `switch` exits the switch, not the loop; Kotlin `break` in `when` inside a loop exits the loop, so emit a loop label
- pitfall: duplicate constant cases are a Go compile error; Kotlin allows them (first wins), dedupe
- pitfall: `switch` on strings/chars fine; on `Double` allowed but keep if-chain for NaN safety
- dialect.md: note `when` branch order = first match

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `WhenLowering` (`lower/WhenLowering.kt`, runs before the expression lowering) classifies each subject `when` by its conditions: all `subject == constant` on an integer/`Char`/`String`/`Boolean` subject -> `GoktOrigins.SWITCH`, all `subject is T` -> `TYPE_SWITCH`, everything else (no subject, ranges, mixes, `Float`/`Double`) stays an if chain. Duplicate constants are dropped (first wins, emptied branches removed). The redundant subject temporary for variables/parameters is removed (Q41). `RangeContainsLowering` rewrites `x in a..b` / `a until b` / `a..<b` and the negations into comparisons (also outside `when`), spilling impure operands to temporaries in Kotlin order. `ExpressionToStatementLowering` keeps the strategy origin when it rebuilds a `when`; `IrToGo` prints `Switch` / `TypeSwitch`. `break`/`continue` inside a `switch` inside a loop use the shared label machinery (`codegen/Labels.kt`, label only when used). Goldens `when_basic`, `when_subjectless`; unit tests in `ExpressionLoweringTest`. Double `==` (`ieee754equals`) is mapped to Go `==` in `Builtins` (needed for the `Double` subject case).
- Deviations from ticket/spec (+ ADR link): `in collection` / `!in` branches moved to S2-03 (no collections yet; added to its scope). The type-switch is a skeleton as the ticket says: nothing maps `Any` or classes to Go yet, so it is covered by an IR-level unit test (`type tests on one subject select the type switch strategy`), not a golden. A non-variable subject is printed `_t1 := f(); switch _t1 {` (Q46). Exhaustive `when` without `else` is unsupported (Q43).
- Findings / open questions added to docs/open-questions.md: Q43, Q46; Q41 updated (subject temporary resolved)
- Verification: `./gradlew build` -> pass; `./gradlew check` -> 15 passed, 1 skipped (int64_semantics); `gofmt -l` and `go vet` on the new goldens -> clean. `expr_when.go` changed intentionally: `when (n)` on a parameter is now `switch n { case 1: ... }` without `_t1 := n`.
