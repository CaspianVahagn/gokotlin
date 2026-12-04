# P-77 · `substring` with constant out-of-range bounds on a literal

| Field | Value |
|---|---|
| Stage / WP | S1 (strings, D7) |
| Depends on | P-62 |
| Route | drone |
| Spec | docs/dialect.md (Strings, D7); `stdlib/src/kotlin/text/Strings.kt` |

## Goal
`"hello".substring(1, 9)` (literal receiver, constant out-of-range bounds) compiles to Go and fails at run time like a non-constant call, instead of a Go compile error ("invalid argument: index 9 out of bounds").

## Scope
- in: the `substring(start)` / `substring(start, end)` intrinsic (`$0[$1:$2]`) when both the receiver and a bound are Go constants. Bind the receiver to a local, as P-62 did for `take` and `drop`, or fold in-range constants. In-range constant calls keep their current output where possible.
- out: turning the Go slice panic into Kotlin's `StringIndexOutOfBoundsException` (D7 documents the panic)

## Acceptance criteria
- [ ] golden: `"hello".substring(1, 9)` and `"hello".substring(7)` compile, pass `go vet`, and panic at run time (`.panic` case); in-range constants unchanged or justified churn
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in the review of P-62 (2026-12-04): the inline `take`/`drop`/`substringBefore`… functions were fixed by slicing a local (`string_slice_constants` golden); `substring` is an intrinsic and was left as it is.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
- Date: 2026-12-04
- Summary: `IntrinsicLowering` binds the receiver of `substring` to a temporary `_t<n>` when the receiver is a string constant and a constant bound is out of range (negative, past the end, start > end); other constant calls keep their output. Goldens `substring_constant_out_of_range` (end bound) and `substring_constant_start_out_of_range` (start bound), both `.panic`.
- Deviations from ticket/spec (+ ADR link): two golden cases because the first panic ends the program.
- Findings / open questions added to docs/open-questions.md: none
- Verification: `./gradlew goldenTest` for the two cases pass; full gate see report.
