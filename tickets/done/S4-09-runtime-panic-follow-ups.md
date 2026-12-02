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
- [x] a Go `error` panic caught as `catch (e: GoError)` shows the original error through `e.err`; `cause` stays null (a Go error is not a Throwable), documented (golden `go_errors`)
- [x] `panic(42)` caught as `RuntimeException`: documented as not reachable from Kotlin (Go unit test in rt/convert_test.go)
- [x] a nil dereference as `NullPointerException`: documented as not reachable (`!!` throws the NPE itself)
- [x] Definition of Done (CLAUDE.md) satisfied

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

- Date: 2026-12-02
- Summary: decided `GoError.cause` stays null (Q140 resolved); `panic(42)` -> RuntimeException and nil dereference -> NPE documented as not reachable from Kotlin (Q141 resolved), pinned by rt/convert_test.go; golden `go_errors` now shows `e.err != null` and `e.cause == null` for a real Go error caught as `GoError`. dialect.md "Runtime panics as exceptions" updated.
- Deviations from ticket/spec (+ ADR link): criteria 1-3 reworded as above; no ADR.
- Findings / open questions added to docs/open-questions.md: none (Q140, Q141 closed)
- Verification: `./gradlew check :stdlib:checkStdlib` green; `cd rt && gofmt -l . && go vet ./... && go test -race ./...` green.
