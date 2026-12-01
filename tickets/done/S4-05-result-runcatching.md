# S4-05 · `Result<T>`, `runCatching`

| Field | Value |
|---|---|
| Stage / WP | S4.5 (plan) |
| Depends on | S4-02, S3-13 |
| Route | drone |
| Spec | docs/spec/05-exceptions.md#constraints |

## Goal
Provide `Result<T>` as a stdlib class and `runCatching` as an inline function built on `try`/`catch`.

## Scope
- in: `Result<T>` (generic stdlib class, not a value class), `success`, `failure`, `isSuccess`/`isFailure`, `getOrNull`, `exceptionOrNull`, `getOrThrow`, `getOrElse`, `getOrDefault`, `map`, `mapCatching`, `fold`, `onSuccess`, `onFailure`, `recover`, `runCatching { }` and `T.runCatching { }`; catches `Throwable` (Kotlin semantics).
- out: Go `(T, error)` <-> `Result` conversion (S5-07/S6); `Result` as value-class representation optimisation; coroutine cancellation.

## Deliverables
- `stdlib/src/kotlin/Result.kt` (new) – class + inline extension functions
- `tests/golden/result.kt` + `.out` + `.go` (new) – success/failure chains, map/fold, getOrThrow rethrow, runCatching around division
- `docs/dialect.md` – "Result"

## Acceptance criteria
- [ ] `runCatching { 1 / 0 }` yields a failure with `ArithmeticException` (needs S4-03)
- [ ] `runCatching { 5 }.map { it * 2 }.getOrNull()` is 10; `fold` calls the right branch
- [ ] `getOrThrow` rethrows the original exception object (same pointer)
- [ ] generated Go uses `Result[T]` Go generics (ADR-0003 rules) and has no leftover closure for inlined `runCatching` beyond the try closure
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Generic methods of `Result` become package funcs (Go has no generic methods): follow ADR-0003 lifting for `map`/`fold`.
- Failure carries `*Throwable`; success carries `T`: struct with both fields, no sum type.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `rt/result.go` (`Result[T]` struct: value and `err Throwable`; `ResultSuccess`, `ResultFailure`, `IsFailure`, `Value`, `Exception`, `String` = `Success(5)` / `Failure(...)`), `rt/result_test.go` (table-driven). `stdlib/src/kotlin/Result.kt`: class `Result<out T>` with intrinsic members and companion `success` / `failure`; inline `runCatching` (both forms, one `try` each), `getOrNull`, `exceptionOrNull`, `getOrThrow`, `getOrElse`, `getOrDefault`, `fold`, `map`, `mapCatching`, `onSuccess`, `onFailure`, `recover`. `TypeMapper.resultType`: `kotlin.Result<T>` is `*rt.Result[T]` (nilable). `tests/golden/result.kt` + `.out` + `.go` (success chain, failure skipping map, getOrThrow rethrow, runCatching around a division, mapCatching, recover, onSuccess/onFailure). The generated Go has one `try` closure per `runCatching` and no other closure.
- Deviations from ticket/spec (+ ADR link): (1) `value` and `failure` are public members read by the inline extensions, not `@PublishedApi internal` (the stdlib has no `PublishedApi`); `failure` is non-null and read only after `isFailure`. (2) The inline functions call the top-level intrinsics `resultSuccess` / `resultFailure` (`rt.ResultSuccess[T]`), not the companion members: an inlined companion call materialises the companion receiver (`unsupported: type kotlin.Result.Companion`). The companion `success` / `failure` remain for user code. (3) `recoverCatching` is not provided. (4) An intrinsic that is a companion member drops its dispatch receiver in `IrToGo.expandIntrinsic` (S3-03: companion members are package-level), a small backend change. (5) `Result` is a pointer (like `Pair`), not a value class, as the ticket allows.
- Findings / open questions added to docs/open-questions.md: Q146 (a constructor call nested as the argument of a companion call inside another call: the companion receiver is spilled into a temporary of its type; the golden binds the exception to a `val`).
- Verification: `./gradlew goldenTest -Pcase=result` pass; `./gradlew :stdlib:checkStdlib` pass; full `./gradlew goldenTest` 123 pass.
