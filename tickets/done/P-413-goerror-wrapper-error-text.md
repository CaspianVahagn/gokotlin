# P-413 · The GoError wrapper formats as the Go error in Go (Q1015)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | P-404 |
| Route | scout |
| Spec | rt/throwable.go (GoErrorBase); docs/dialect.md (Exceptions, Calling Go) |

## Goal
A `GoError` that reaches Go as an `any` through an `Any` / `T` (`sprintf("%v", s)`) prints `EOF`, not `GoError: EOF`, without any call-site helper.

## Scope
- in: `GoErrorBase.Error()` returns the wrapped error's text (fmt prefers `Error()` over `String()`); `Unwrap()` already exists. Kotlin's `toString()` of a GoError stays `GoError: EOF` (check every place that builds Kotlin text from `Error()`: `rt.ToString`, uncaught-exception printing, `message`, stack traces, `Throwable.toString`, and keep them on the Kotlin form).
- out: the static-type rule of P-404 (stays; this makes the `Any` path agree).

## Solution (decided with the owner 2026-12-19)
Override `Error()` on GoErrorBase; route Kotlin text through a separate method (e.g. the existing `String()` / a `KotlinString()`), audit callers with grep.

## Acceptance criteria
- [ ] golden `go_error_any_format`: `val s: Any = eof!!; sprintf("%v", s)` prints `EOF`; `%w` + `errors.is` reach `io.EOF`; `println(s)` and `"$s"` still print `GoError: EOF`; an uncaught GoError's crash text unchanged
- [ ] rt table test for Error / String / Unwrap of the wrapper
- [ ] Q1015 closed
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-20)

- Summary: `GoErrorBase.Error()` is `err.Error()`. `ThrowableBase` keeps Kotlin's text in the unexported `kotlinText()` (`Error()` and `String()` of every other exception call it) and `rt.ThrowableText(t)` returns it for any Throwable. Audit of every `.Error()` that builds Kotlin text: `CauseMessage` (`Exception(cause)` message), `StackTraceToString` (head and `Caused by:`, hence the uncaught report in `try.go`), `failureText` (`testing.go`), `Result.String` (`result.go`) now use `ThrowableText`; `rt.ToString` / templates / `println` use `String()` (unchanged); `message` is the stored text; `HashCode` and `convert.go` read Go errors, not Throwables. No `.Error()` of a Throwable in the IrToGo templates (only the `@GoIntrinsic` `$0.Err().Error()` of `GoError.text`, a Go error).
- Deviations: the golden is `go_error_any_format` as asked; `%w` takes the typed `e` there (`go vet` rejects `%w` with an `Any`); `go_error_into_any` changed on purpose: its `Any` line is `EOF` now (was `GoError: EOF`), comments and dialect.md (Go interop, Errors; exceptions list) updated.
- Tests: rt `TestGoErrorTexts` (Error / String / ThrowableText / ToString / `%v` / Unwrap / Message / trace / cause message / Result), `TestErrorText` on `ThrowableText`; goldens `go_error_any_format`, `go_error_into_any` and the GoError neighbours pass. Q1015 closed.
