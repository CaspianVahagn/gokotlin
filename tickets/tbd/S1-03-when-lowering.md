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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
