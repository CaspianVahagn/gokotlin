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
