# S3-20 · Equality follow-ups: `hashCode` of `Any`, enum `toString`, float bits (S3-12 follow-up)

| Field | Value |
|---|---|
| Stage / WP | S3-20 (follow-up) |
| Depends on | S3-12 |
| Route | drone |
| Spec | docs/dialect.md#equality-and-tostring-s3-12-d20 |

## Goal
Close the three gaps of S3-12 that the POC reports as unsupported: `hashCode()` of values typed `Any`, a `toString` override in an enum, and `rt.Equals` of floating point values by their bits (Q105, Q108, Q109).

## Scope
- in: `rt.HashCode(v any) int` with Kotlin's hash codes of the primitive types and `String` (the Java rules for `String`), and `x.hashCode()` of `Any` through it; a `toString` override of an enum replaces the entry-name table's `String()`; `rt.Equals` compares floats by bits.
- out: the default `hashCode` / `toString` of a class without an override (Q107, decided separately).

## Deliverables
- `rt/equals.go`, `rt/hash.go` (new) with table-driven tests (`rt/hash_test.go`)
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/ClassCodegen.kt` – `declareEnum` (the override check of S3-12)
- `tests/golden/equality.*` – the new cases; `tests/golden/enums_unsupported.*` (the enum case changes)

## Acceptance criteria
- [ ] `Any`-typed `x.hashCode()` of `1`, `"a"` and a `Double` prints Kotlin's hash code (golden `equality`)
- [ ] a `toString` override in an enum prints the override in `"$c"` (golden `enums`)
- [ ] `rt.Equals(NaN, NaN)` is true; the unit tests cover the change
- [ ] `./gradlew goldenTest` green; `gofmt -l` empty, `go vet` clean; Definition of Done (CLAUDE.md) satisfied

## Notes
Q105, Q108, Q109 (docs/open-questions.md). An enum `toString` override must still leave `name` and `ordinal` working.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
