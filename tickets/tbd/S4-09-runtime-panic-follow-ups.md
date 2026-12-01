# S4-09 · Go runtime panic follow-ups: `GoError` cause, Kotlin-level GoError tests (S4-03 follow-up)

| Field | Value |
|---|---|
| Stage / WP | S4.3 follow-up (plan) |
| Depends on | S4-03 |
| Route | drone |
| Spec | docs/spec/05-exceptions.md#go-runtime-panic-conversion-s4-03 |

## Goal
Close the S4-03 acceptance criteria that the first pass could not meet: a Go `error` caught as `GoError` whose original error is reachable as
`cause`, and Kotlin-level tests for the rows of the conversion table that no Kotlin code can provoke yet.

## Scope
- in: decide `GoError.cause` (null today, Q140: either keep it null and change the acceptance, or make `cause` the error when it is a Throwable);
  a Kotlin test that reaches `GoError` and `RuntimeException`-from-a-value (`panic(42)`) without Go unit tests only, e.g. an intrinsic that panics
  with a value of the stdlib, or a bind (S5) call that returns an error; the nil receiver case of the golden `runtime_panics` (a nil dereference
  written without `!!`).
- out: the fatal Go runtime errors (not recoverable, documented in dialect.md); other stdlib string panics (S4-08).

## Deliverables
- `rt/throwable.go` / `rt/convert.go` – the `cause` decision if it changes
- `tests/golden/runtime_panics.kt` + `.out` + `.go` – the new cases
- `docs/dialect.md` "Runtime panics as exceptions" and docs/open-questions.md (Q140, Q141 closed)

## Acceptance criteria
- [ ] a Go `error` panic caught as `catch (e: GoError)` shows the original error through `e.err` and the documented `cause`
- [ ] `panic(42)` caught as `RuntimeException` in a golden (`.out` shows the value)
- [ ] a nil dereference caught as `NullPointerException` in a golden, or documented as not reachable
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- S4-03 progress note: a Go error is not a Throwable, so `cause` is null today (Q140).
- Q141: no Kotlin code panics a Go value today; the stdlib panics with strings (Q135, S4-08).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
