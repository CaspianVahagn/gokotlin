# S3-21 · Type tests of final-class operands fold to constants (S3-07 / S3-08 follow-up)

| Field | Value |
|---|---|
| Stage / WP | S3-21 (follow-up) |
| Depends on | S3-08 |
| Route | drone |
| Spec | docs/dialect.md#casts-s3-08-adr-0005 |

## Goal
Make `x is T` with a static operand type that is a final class of the user's code a constant (Q110): the static type decides the answer, so no run-time test is needed.

## Scope
- in: `x is T` / `x !is T` where the static type of `x` is a subtype of `T` (true) or a final class that is not a subtype of `T` (false); the operand is evaluated first when it has effects, as Kotlin does.
- out: tests of an `Any` / interface operand (S3-08, unchanged); `as` of a final class value (unchanged).

## Deliverables
- `compiler/backend/src/main/kotlin/gokotlin/backend/IrToGo.kt` – `typeOperator`
- `tests/golden/casts.*` – one line added for the final-class operand (the `.out` changes)

## Acceptance criteria
- [ ] `Pair2(1) is Node` with `Pair2 : Node` prints `true`; a final class not in the hierarchy prints `false` (golden `casts`)
- [ ] `./gradlew goldenTest` green; `gofmt -l` empty, `go vet` clean; Definition of Done (CLAUDE.md) satisfied

## Notes
Q110 (docs/open-questions.md). A type test of `Any` or an interface is unchanged.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
