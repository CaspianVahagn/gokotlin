# S4-01 · `rt.Throwable` + stdlib exception hierarchy

| Field | Value |
|---|---|
| Stage / WP | S4.1 (plan) |
| Depends on | S3-06 |
| Route | scout |
| Spec | docs/spec/05-exceptions.md#hierarchy-rt--stdlib |

## Goal
Provide `rt.Throwable` (Go struct implementing `error`) and the Kotlin stdlib exception classes on top of the S3-06 inheritance scheme.

## Scope
- in: `rt.Throwable{Message *string, Cause *Throwable, Kind string, Stack []uintptr}` with `Error()`, `Unwrap()`, stack captured at construction via `runtime.Callers`; stdlib Kotlin classes `Throwable`, `Exception`, `Error`, `RuntimeException`, `IllegalArgumentException`, `IllegalStateException`, `NullPointerException`, `IndexOutOfBoundsException`, `ArithmeticException`, `ClassCastException`, `UnsupportedOperationException`, `NoSuchElementException`, `GoError` (wraps Go `error`); `message`, `cause`, `printStackTrace()`, `stackTraceToString()`; user subclasses `class MyEx(msg: String): Exception(msg)`.
- out: throw/try (S4-02); runtime panic conversion (S4-03); `Result` (S4-05); `@Throws` -> error returns (S6, not POC); suppressed exceptions API (added by S4-04 only as needed).

## Deliverables
- `rt/throwable.go` (new) – struct, constructors, `ToThrowable(any) *Throwable` stub extended in S4-03; `rt/throwable_test.go` (`go test ./...` in rt/)
- `stdlib/src/kotlin/Exceptions.kt` (new) – hierarchy declared in Kotlin, bodies delegating to `rt`
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/ThrowableLowering.kt` (new) – maps stdlib `Throwable` to the `rt` type (stdlib class declared `@GoRuntime`/intrinsic per S2-06 mechanism, or generated with S3-06 scheme: decide, note in S3-06 ADR addendum)
- `tests/golden/exceptions_basic.kt` + `.out` (new) – construction, message, cause, subclass, `is` checks on instances (no throwing yet)
- `docs/dialect.md` – "Exceptions"

## Acceptance criteria
- [ ] `val e = IllegalStateException("x", RuntimeException("y"))`: `e.message` = `x`, `e.cause?.message` = `y`
- [ ] user subclass `class AppEx(m: String) : Exception(m)` is `is Exception`, `is Throwable`, not `is RuntimeException`
- [ ] `*rt.Throwable` satisfies `error`; `errors.Unwrap` returns the cause (Go unit test)
- [ ] stack captured at construction, not at throw (unit test)
- [ ] `println(e)` prints `IllegalStateException: x` (Kind: message)
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Subclass identity: `Kind` string vs Go struct type; `catch (e: X)` must work with S3-06 embedding `is` check. Prefer the `_vt` interface check; `Kind` only for printing.
- `Message *string` is nullable (D11).
- Typed-nil trap: a nil `*Throwable` stored in `error` is non-nil; never return `*Throwable` typed nil as `error`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
