# S4-08 · The standard library throws real exception types

| Field | Value |
|---|---|
| Stage / WP | S4.4 (plan) |
| Depends on | S4-02 |
| Route | drone |
| Spec | docs/spec/05-exceptions.md#hierarchy-rt--stdlib |

## Goal
Every failure that the stdlib reports with a Go string panic (`panicEmptyCollection(...)` and the other `panic("...")` intrinsics) throws the Kotlin exception that Kotlin throws, so that `catch (e: NoSuchElementException)` works.

## Scope
- in: `panicEmptyCollection` (`List is empty.`, `Collection is empty.`, `Char sequence is empty.`, `Collection contains no element matching the predicate.`, `Empty collection can't be reduced.`) -> `rt.NewNoSuchElementException`; the `NumberFormatException` messages of `toInt` / `toDouble` (add the exception class to rt, stdlib and `TypeMapper.EXCEPTIONS` first); the intrinsics in `stdlib/src/kotlin` that panic with a bare string.
- out: Go runtime panics (index out of range, divide by zero), S4-03; `require` / `check` / `error` / `TODO`, S2-09.

## Deliverables
- `stdlib/src/kotlin/collections/Aggregates.kt` – the intrinsic builds the exception
- `rt/throwable.go`, `stdlib/src/kotlin/Exceptions.kt`, `TypeMapper.EXCEPTIONS` – `NumberFormatException` if needed
- golden cases that show the panic text: `collection_empty.panic` and the `.go` files that contain `panic("...")` of the stdlib
- `docs/dialect.md` – the "Differences from Kotlin" notes on empty collections

## Acceptance criteria
- [ ] `listOf<Int>().first()` inside `try` is caught by `catch (e: NoSuchElementException)` (new golden `try_stdlib`)
- [ ] uncaught, it prints `Exception in thread "main" NoSuchElementException: List is empty.`
- [ ] `./gradlew goldenTest` green; Definition of Done (CLAUDE.md) satisfied

## Notes
Found by S4-02: until this ticket an uncaught stdlib panic prints `RuntimeException: <text>` (the `rt.ToThrowable` of a string), and `catch (e: Exception)` catches it as a `RuntimeException`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
