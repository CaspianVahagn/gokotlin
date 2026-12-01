# S4-07 · Kotlin-level failure tests waiting for `throw` (S3-14 and S3-16 follow-up)

| Field | Value |
|---|---|
| Stage / WP | S4.7 follow-up (plan) |
| Depends on | S4-02, S2-09 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#final-class-s3-01 |

## Goal
Cover the failing paths that the S3-14 and S3-16 goldens could not test without `throw` (Q119, Q121).

## Scope
- in: `require(...)` in a value class `init` that fails (`IllegalArgumentException` from `NewX`), tested in a golden with `.out` and the exception message.
- in: a `lazy` initialiser that throws: the exception propagates, the next read runs the initialiser again and returns its value (the Kotlin-level twin of `TestLazyRetriesAfterPanic`).
- out: the exception hierarchy itself (S4-01, done).

## Deliverables
- `tests/golden/value_class_require.kt` + `.out` (new), with the failing `init` caught by `try`
- `tests/golden/delegation_retry.kt` + `.out` (new)
- `docs/open-questions.md` – Q119 and Q121 closed

## Acceptance criteria
- [ ] the value class golden catches the `IllegalArgumentException` of a failing `require` in `init` and prints its message
- [ ] the lazy golden prints the exception once, then the value on the second read, with the initialiser run twice
- [ ] `./gradlew goldenTest` green; gofmt/vet clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- `require` needs S2-09 (preconditions); until then use `throw IllegalArgumentException(...)` in the `init` block.
- The lazy retry relies on rt.Lazy keeping the value unset after a panic (rt/lazy.go, `TestLazyRetriesAfterPanic`).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: added `tests/golden/value_class_require.kt` (a failing `require` in a value class `init`, caught by `try`, prints the message; the exception stops the construction) and `tests/golden/delegation_retry.kt` (a `lazy` whose initialiser throws once: the exception reaches the reader, the next reads run the initialiser again and return 42, `attempts` is 2). Both registered in `LineCoverageTest`. Q119 and Q121 closed in `docs/open-questions.md`. No compiler change was needed.
- Deviations from ticket/spec (+ ADR link): none. `require` (S2-09) was used instead of the `throw` fallback in the ticket.
- Findings / open questions added to docs/open-questions.md: none (Q119, Q121 resolved)
- Verification: `./gradlew goldenTest -Pcase=value_class_require` and `-Pcase=delegation_retry` pass; full `./gradlew check` (125 cases) pass.
