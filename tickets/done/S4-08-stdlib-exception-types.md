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
- Date: 2026-12-02
- Summary: `panicEmptyCollection` (stdlib/src/kotlin/collections/Aggregates.kt) is now `panic(rt.NewNoSuchElementException(rt.Ptr($0), nil))` for `first`/`last`/`single`/`min`/`max` and the string `first`/`last`; `reduce` on an empty list uses a new intrinsic `panicUnsupportedOperation` (`rt.NewUnsupportedOperationException`). `NumberFormatException` is added: `rt/throwable.go` (`NumberFormatException`, `NumberFormatExceptionBase`, constructors), `stdlib/src/kotlin/Exceptions.kt`, `TypeMapper.EXCEPTIONS`. `rt/strutil/strutil.go` panics with `rt.NewNumberFormatException` (the message `For input string: "x"` as on the JVM) instead of a string; `rt/strutil/strutil_test.go` checks the panic value's type, its IllegalArgumentException supertype and its text. Goldens: `tests/golden/try_stdlib.kt` + `.out` + `.go` (catch of NoSuchElementException, NumberFormatException as IllegalArgumentException, reduce as UnsupportedOperationException); `collection_empty.panic` now `Exception in thread "main" NoSuchElementException: List is empty.`; the `.go` of collection_aggregates, collection_search, generics_stdlib, nullability, strings, strings_utf8 change only their panic line. `docs/dialect.md` (empty collections, string conversions, Q135 note).
- Deviations from ticket/spec (+ ADR link): `reduce` on an empty list is `UnsupportedOperationException` (not `NoSuchElementException` as the ticket's list said), because that is the class Kotlin throws for it; so there are two stdlib panic intrinsics. The ticket's `docs/spec/05-exceptions.md` hierarchy was not edited. Still bare string panics (not in scope, dialect.md): `repeat` and `take`/`drop` with a negative count, an out-of-range `substring`.
- Findings / open questions added to docs/open-questions.md: Q135 resolved (empty collections and numbers); no new Q row.
- Verification: `./gradlew goldenTest` pass (127 cases, after `-PupdateGolden` for the six panic lines listed above); `(cd rt && gofmt -l . && go vet ./... && go test ./...)` pass.
