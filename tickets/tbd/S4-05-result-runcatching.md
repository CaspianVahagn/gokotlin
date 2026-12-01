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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
