# S4-03 · Go runtime panics -> Kotlin exceptions

| Field | Value |
|---|---|
| Stage / WP | S4.3 (plan) |
| Depends on | S4-02 |
| Route | drone |
| Spec | docs/spec/05-exceptions.md#go-runtime-panic-conversion-s4-03 |

## Goal
Convert recovered Go runtime panics and `error` values to the matching Kotlin exceptions in `rt.ToThrowable`.

## Scope
- in: `runtime.Error` index/slice out of range -> `IndexOutOfBoundsException`; nil pointer dereference -> `NullPointerException`; integer divide by zero -> `ArithmeticException` (`/ by zero`); interface conversion -> `ClassCastException`; other `error` -> `GoError{Err}`; any other value -> `RuntimeException` with `fmt.Sprint`; `*rt.Throwable` unchanged; `runtime.Error` message matching strategy (string prefix match is fragile: pin Go 1.27 messages in tests).
- in: stack for converted exceptions taken at recovery site plus original panic stack if cheaply available.
- out: stack-trace line assertions (S4-06); `!!` panic (S3-09 already panics with `*Throwable`); map-nil-write, close of closed channel, stack overflow (fatal, not recoverable: document).

## Deliverables
- `rt/convert.go` (new) – `ToThrowable` full implementation; `rt/convert_test.go` (each runtime panic provoked and converted; `go test ./...` in rt/)
- `tests/golden/runtime_panics.kt` + `.out` (new) – array index, `1 / 0`, nil receiver via nullable !! alternatives, failing cast, each caught as the Kotlin type
- `docs/dialect.md` – "Runtime panics as exceptions"

## Acceptance criteria
- [ ] `try { list[10] } catch (e: IndexOutOfBoundsException) { println("ioobe") }` prints `ioobe`
- [ ] `try { 1 / zero } catch (e: ArithmeticException) { println(e.message) }` prints `/ by zero`
- [ ] failing `as` caught as `ClassCastException`
- [ ] Go `error` panic caught as `catch (e: GoError)` and `e.err`/`cause` is the original error
- [ ] unknown panic value (`panic(42)`) caught as `RuntimeException`
- [ ] Go unit tests assert the conversion table in 05-exceptions.md
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Integer `/` on floats does not panic (Inf), do not convert.
- Matching `runtime.Error` is by `Error()` text; use `errors.As(&runtime.Error)` plus text predicates, isolated in one function for Go-version bumps (Q9 toolchain notes).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
