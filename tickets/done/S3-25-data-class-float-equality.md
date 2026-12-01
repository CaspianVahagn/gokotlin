# S3-25 · Data class `Double` / `Float` equality follows Kotlin's `compareTo`

| Field | Value |
|---|---|
| Stage / WP | S3.2 follow-up (plan) |
| Depends on | S3-02 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#equality--tostring-s3-12-d20 |

## Goal
The generated `equals` of a `data class` compares `Double` and `Float` fields the way Kotlin/JVM does (`NaN == NaN`, `0.0 != -0.0`), not with Go's IEEE `==` (Q117).

## Scope
- in: `Double` and `Float` properties of a data class (and of a value class over them, if the same path shows it) in the generated `Equals`.
- out: the `==` of two `Double` values in user code (IEEE, as the dialect says); `Comparable` ordering (S3-11).

## Deliverables
- `compiler/backend/.../IrToGo.kt` or `ClassCodegen.kt` – the `ieee754`/`!=` of a floating field of a data class member compares the bits or uses `rt.EqDouble` / `rt.EqFloat` (new helpers)
- `rt/compare.go` (or `rt/hash.go`) – `EqDouble`, `EqFloat` with a table-driven test (`rt/compare_test.go` exists)
- `tests/golden/data_class.kt` – a `Double` field with NaN and `-0.0` cases; `.out` shows Kotlin's answers
- `docs/dialect.md` – the data class section: remove the IEEE note, Q117 closed

## Acceptance criteria
- [ ] `D(Double.NaN) == D(Double.NaN)` is `true`; `D(0.0) == D(-0.0)` is `false` (as on the JVM)
- [ ] the `rt` helpers have table-driven Go tests
- [ ] `./gradlew check :stdlib:checkStdlib` green; `gofmt -l` and `go vet` clean
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- The fir2ir `equals` body of a data class compares a `Double` field with `!=` (IEEE, Q117); the codegen must choose the helper for the field type, not the IR.
- `hashCode` of `Double` already uses the canonical NaN bits (`rt.HashDouble`), so the hash and the equality agree after this ticket.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `rt/compare.go`: `EqDouble` / `EqFloat` (equal bits, both NaN equal; canonical NaN) with table-driven tests in `rt/compare_test.go` (`TestEqDouble`, `TestEqFloat`). `compiler/backend/.../IrToGo.kt` `dataClassFloatEquality`: inside a generated data-class `equals` (origin `GENERATED_DATA_CLASS_MEMBER`), an `==` / `!=` of two Double or two Float operands is `rt.EqDouble` / `rt.EqFloat`; user `==` is unchanged (IEEE). Found on the way: `-0.0` as a Go constant is `+0.0`, so a negative-zero literal is `math.Copysign(0, -1)` (`Operators.negativeZero`, used by `floatLit` and the `unaryMinus` of a zero literal). `tests/golden/data_class.kt` has a `Measure(Double, Float)` class with NaN, -0.0 and user-`==` cases; `.out` and `.go` updated. docs/dialect.md data-class section: IEEE note replaced; Q117 resolved in docs/open-questions.md.
- Deviations from ticket/spec (+ ADR link): the value-class `equals` (S3-14) is not changed (only the data class path, as the ticket's scope says "and of a value class ... if the same path shows it": it does not, its equals goes through the generic path). No ADR.
- Findings / open questions added to docs/open-questions.md: none new (Q117 resolved).
- Verification: `./gradlew check :stdlib:checkStdlib` (116 golden cases passed, 0 failed; build successful); `cd rt && gofmt -l . && go vet ./... && go test -race ./...` clean.
