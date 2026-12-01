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
- [x] `Any`-typed `x.hashCode()` of `1`, `"a"` and a `Double` prints Kotlin's hash code (golden `equality`)
- [x] a `toString` override in an enum prints the override in `"$c"` (golden `enums`)
- [x] `rt.Equals(NaN, NaN)` is true; the unit tests cover the change
- [x] `./gradlew goldenTest` green; `gofmt -l` empty, `go vet` clean; Definition of Done (CLAUDE.md) satisfied

## Notes
Q105, Q108, Q109 (docs/open-questions.md). An enum `toString` override must still leave `name` and `ordinal` working.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `rt/hash.go` gains `Hasher` and `HashCode(v any) int` (null 0; a `HashCode()` method decides; `int` / `int64` / `int16` / `int8` / `rune` / `bool` / `float64` / `float32` / `string` hash as the Kotlin helpers; a class instance without the method hashes its address, Q107; any other value panics). `IrToGo.anyCall` maps `x.hashCode()` of `Any` to `rt.HashCode`, and `ClassCodegen.anyMemberCall` does the same for an interface receiver. `rt/equals.go` compares floats by bits in `Equals` (`scalarEqual`, also for the boxes of `Double?`). `ClassCodegen.declareEnum` emits a user `toString` as `String()` and skips the entry-name table's `String()` then; `enumCall` reads `name` from the table only for an enum that overrides `toString` (other enums keep `c.String()`). `docs/dialect.md` (equality section, enum table) documents the 32-bit result in the 64-bit Int and the float rule.
- Deviations from ticket/spec (+ ADR link): none in behaviour. `rt.HashCode` panics for a value that has no Kotlin hash it can reproduce (an enum or slice held in `Any`), see Q127; the default class hash is the address, the decision of Q107 is not taken.
- Findings / open questions added to docs/open-questions.md: Q127 (enum value in `Any` panics in `rt.HashCode`). Q105, Q108, Q109 marked resolved.
- Verification:
  - `mise exec -- ./gradlew goldenTest -Pcase=equality` → pass (new lines: `Any` hashes 1 / 97 / 1074003968 / 1, NaN hash 2146959360, `nan == nan` true, `-0.0 == 0.0` false, IEEE primitive `==` false)
  - `mise exec -- ./gradlew goldenTest -Pcase=enums` → pass (the `Tag` enum with a `toString` override prints `tag#1`, `tag#2 BETA 1`, `tag#2`)
  - `mise exec -- ./gradlew check :stdlib:checkStdlib` → 105 passed, BUILD SUCCESSFUL
  - `(cd rt && gofmt -l . && go vet ./... && go test ./...)` → pass
  - golden `.out` files were written from `go run` of the generated program (the runner's `-PupdateGolden` writes only `.go`)
