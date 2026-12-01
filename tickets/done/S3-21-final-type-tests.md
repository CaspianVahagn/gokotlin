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
- [x] `./gradlew goldenTest` green; `gofmt -l` empty, `go vet` clean; Definition of Done (CLAUDE.md) satisfied

## Notes
Q110 (docs/open-questions.md). A type test of `Any` or an interface is unchanged.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `IrToGo.typeOperator` calls `staticTypeTest` for `is` / `!is` (after the erased-type check): when the operand's static type is a non-null user class, a subtype of the target (or `Any`) gives `true` and a final class that is not a subtype gives `false`; `!is` negates. `isSubclass` walks the IR supertypes. A non-constant, non-object, non-enum-entry operand is kept: `rt.Const(x, answer)` (new in `rt/cast.go`, table test `TestConst`), so its effects run first and an unused local is still read. Open operands and nullable types keep the run-time test. `docs/dialect.md` (casts section) documents it.
- Deviations from ticket/spec (+ ADR link):
  - an operand with effects is passed to `rt.Const` instead of `_ = expr` or a temporary: `IrToGo` has no statement context inside an expression. A read of a local, a parameter, a constant, an object or an enum entry folds to the bare constant; `readsOf` does not count a folded read as a use, so S1-11 emits `_ = x` after the declaration. The purity rule of `IrKit.isPure` needs a `GoktContext`, so it is mirrored inline.
  - the `false` answer is not reachable from accepted source: the Kotlin 2.4.21 frontend reports `Solo(2) is Node` (a final class unrelated to the target) as an error, and `@Suppress` does not lift it. The golden covers the reachable answers (`true`, and `!is` of a subtype). The acceptance check "a final class not in the hierarchy prints false" is therefore not met by a golden; the branch is code-only. Q126.
- Findings / open questions added to docs/open-questions.md: Q126. Q110 marked resolved.
- Verification:
  - `mise exec -- ./gradlew goldenTest -Pcase=casts` → pass (new `finalOperands`: `Pair2(1) is Node` true, `!is` false, `p is Node` / `Pair2` / `Any` true, `madePair()` evaluated first for `is` and `!is`)
  - `mise exec -- ./gradlew check :stdlib:checkStdlib` → 105 passed, BUILD SUCCESSFUL
  - `(cd rt && gofmt -l . && go vet ./... && go test ./...)` → pass
