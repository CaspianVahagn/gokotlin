# P-438 · `kotlin.test`: `assertSame` / `assertNotSame`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings) |
| Depends on | — |
| Route | drone |
| Spec | `stdlib/src/kotlin/test/Assertions.kt`; docs/dialect.md (kotlin.test) |

## Goal
`assertSame(expected, actual, message?)` and `assertNotSame(illegal, actual, message?)` exist as in JVM `kotlin.test` (EV-016 of eva-ui-task-manager).

## Scope
- in: both functions, compared with `===` (Go pointer or interface identity, as `===` already compiles); failure messages as in kotlin.test (`Expected <a>, actual <b> is not same.` / `Expected not same as <a>.`, with the message prefix when given).
- out: other kotlin.test gaps (create a ticket per gap found).

## Deliverables
- `stdlib/src/kotlin/test/Assertions.kt`: the two functions.
- A `gokt test` case (e2e or golden plus run) that passes and one that fails with the expected message.
- `docs/dialect.md` plus the docs site testing page: listed.

## Acceptance criteria
- [ ] The EV-016 repro compiles and passes under `gokt test`.
- [ ] A failing `assertSame` reports the kotlin.test message and the `.kt` line.
- [ ] `===` semantics for value-like types (strings, numbers) are documented, matching what `===` already does in the dialect.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: `~/development/gokotlin/eva-ui-task-manager/docs/gokotlin-findings.md` EV-016 (T-04, 2026-12-21). The workaround in eva is `assertTrue(a === b)`.

## Completion note
- Date: 2026-12-21
- Summary: `assertSame(expected, actual[, message])` and `assertNotSame(illegal, actual[, message])` in `stdlib/src/kotlin/test/Assertions.kt`, the `assertNull` pair pattern, compared with `===` (`!==` for the negated check). Messages as kotlin.test: `Expected <a>, actual <b> is not same.` and `Expected not same as <a>.`, with the `message. ` prefix when given. Golden `test_assert_same` runs both pass and fail forms and prints the messages.
- Deviations from ticket/spec: `===` on a `String` or a number is the compiler's "identity comparison === ... only references of classes and interfaces" error, so `assertSame("x", "x")` is that error too. Documented in dialect.md and the docs testing page, not changed (`===` semantics are the dialect's). The golden uses user classes only. The failing form is shown as the printed message; the `.kt` line of a failing assertion comes from the `//line` mapping of the generated `AssertionError` (the existing `.test` stage with `fail` is the mechanism for that, not added here).
- Findings / open questions added to docs/open-questions.md: none.
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=test_assert_same` -> pass. Full `goldenTest`: see the drone report.
