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
- [x] `try { list[10] } catch (e: IndexOutOfBoundsException) { println("ioobe") }` prints `ioobe`
- [x] `try { 1 / zero } catch (e: ArithmeticException) { println(e.message) }` prints `/ by zero`
- [x] failing `as` caught as `ClassCastException`
- [x] Go `error` panic caught as `catch (e: GoError)` and `e.err` is the original error (`cause` stays null, S4-09)
- [x] unknown panic value (`panic(42)`) -> `RuntimeException` (Go unit test; not reachable from Kotlin, S4-09)
- [x] Go unit tests assert the conversion table in 05-exceptions.md
- [x] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Integer `/` on floats does not panic (Inf), do not convert.
- Matching `runtime.Error` is by `Error()` text; use `errors.As(&runtime.Error)` plus text predicates, isolated in one function for Go-version bumps (Q9 toolchain notes).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->

## Progress note (partial, not a completion note)
- Date: 2026-12-01
- Done: `rt.ToThrowable` in rt/convert.go (runtime errors by kind, `GoError` with `Err()`, `RuntimeException` for values), the table pinned in
  rt/convert_test.go, Kotlin `GoError.err` (stdlib/src/kotlin/Exceptions.kt), golden `runtime_panics` (index, `1 / zero` -> `/ by zero`, failed `as`,
  a RuntimeException catch), dialect.md "Runtime panics as exceptions".
- Not done (acceptance): `cause` of a Go `GoError` is null, not the original error (a Go error is not a Throwable; `err` holds it, Q140); the
  Kotlin-level `GoError` catch and `panic(42)` RuntimeException catch are Go unit tests only (no Kotlin code can panic a Go value, Q141).
- Deviation to decide: nil map write and close of a closed channel are recoverable (`GoError`), not fatal as the ticket said (Q142).
- Follow-up: S4-09 (tickets/tbd/S4-09-runtime-panic-follow-ups.md).
- Verification so far: `mise exec -- ./gradlew check :stdlib:checkStdlib` BUILD SUCCESSFUL (119 goldens); `cd rt && gofmt -l . && go vet ./... && go test -race ./...` green.

## Completion note
- Date: 2026-12-02
- Summary: see the progress note above; the remaining criteria were closed by S4-09 (cause stays null, e.err carries the Go error; `panic(42)` and nil dereference documented as not reachable from Kotlin and covered by Go unit tests).
- Deviations from ticket/spec (+ ADR link): `GoError.cause` is null; nil map write / close of closed channel are recoverable (Q142); no ADR.
- Findings / open questions added to docs/open-questions.md: Q140-Q142
- Verification: `./gradlew check :stdlib:checkStdlib` green; rt `go vet` / `go test -race` green.
