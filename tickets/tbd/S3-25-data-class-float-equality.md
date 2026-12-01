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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
