# P-475 · Equality of boxed values: `Double?` properties, `List<Id?>`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-472 |
| Route | scout |
| Spec | docs/dialect.md (equality), ADR-0059 |

## Goal
Two values that are equal in Kotlin are equal in the generated Go, also when a nullable value is a box, and equal objects have equal hashes.

## Evidence (also 0.18.0-alpha, silently wrong)
- Q1161: two equal `List<Id?>` (`Id` a value class) are never equal: `rt.Equals` hands the box `*Id` to `Id.Equals`, which asserts `Id`.
- Q1160: a data class property `Double?` / `Float?` compares with Go's `==`: two NaN are unequal and `0.0 == -0.0`, while the hashes follow Kotlin.

## Scope
- in: `rt.Equals` reads the box of a value class (also inside a map value, a nested list, `Any`), and the typed form in `ElementEquality` where it is simple
- in: `rt.EqPtrDouble` / `rt.EqPtrFloat` in the generated `equals` only; `a == b` of two `Double?` in user code stays IEEE as in Kotlin
- in: Q1163, a type parameter spelled like the receiver of its class (`class Ox<o>`)
- out: the hash of `List<UByte>` (Q1162, only the number differs)

## Acceptance criteria
- [x] golden: `List<Id?>`, `Map<String, Id?>`, `Id?` in `Any`, a value class with several fields, `Double?` / `Float?` properties with NaN, -0.0 and null; equal objects have equal hashes
- [x] rt table tests for the same values; no new reflection
- [x] Q1160, Q1161, Q1163 moved to `docs/close_questions.md`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-24
- Summary: `rt.Equals` reads the box of a value class (`valueBox`: the pointed-to type declares `Equals`, which only a value class does); the generated `equals` compares two `Double?` / `Float?` with `rt.EqPtrDouble` / `rt.EqPtrFloat` (`rt/null.go`, `IrToGo.boxedEquality`); `ElementEquality` compares `Id?` of a value class of one Go-comparable property with `rt.EqPtr` (`slices.EqualFunc`); `GoNames.receiver` avoids type parameter names. Golden `equality_boxes` (output of JVM Kotlin), rt tests in `equals_test.go`. `docs/dialect.md`, CHANGELOG.
- Deviations: a value class with several properties is covered by the rt test (no JVM counterpart for the golden).
- Findings: none.
- Verification: `goldenTest -Pcase=equality_boxes` pass; rt `gofmt`, `vet`, `test` pass; full `goldenTest` at the end of the batch.

### Amendment (2026-12-24): the box test without a cost for classes

`valueBox` ran `reflect.Type.Implements` on both operands of every comparison of a class with an `equals`. It is gone: `rt.Equals` calls the `Equals` of the box (Go promotes the method of `Id` to `*Id`), and that method reads its argument as a value or a box, `o, ok := rt.Unboxed[Id](other)` (was `other.(Id)`, the same two statements; `IrToGo.generatedEquals`). An `equals` that the program writes for a value class starts with `other = rt.Unbox[Id](other)` (`valueEqualsEntry`), golden `equality_box_own_equals`. Neither helper reflects.

`Equals(x, y)`, ns/op, three alternating runs (0.18.0 + P-464..P-473 / first version of P-475 / now), Go 1.27, no allocation but the boxes of the first version (2 of 32 B):

| operands | before P-475 | first version | now |
|---|---|---|---|
| two `*T` with `Equals`, equal | 21.4, 22.3, 17.7 | 57.5, 57.1, 57.5 | 20.8, 21.1, 22.3 |
| two `*T`, different | 19.2, 19.1, 18.5 | 61.8, 70.2, 54.4 | 22.8, 21.0, 21.6 |
| a value class of a string by value | 20.9, 19.9, 19.8 | 26.0, 27.6, 41.6 | 20.2, 20.4, 19.7 |
| two boxes of it | 18.0, 18.3, 19.3 (wrong answer) | 315, 333, 336 | 29.2, 25.3, 27.0 |
| lists of four `*T` | 176, 176, 157 | 373, 385, 307 | 190, 210, 173 |

`BenchmarkEquals` in `rt/equals_test.go` keeps them. Findings: Q1185 (the `equals` of a class that accepts a value of another type gets the box of a nullable type parameter value, also for `Int?` in 0.18.0-alpha), Q1186 (lists of different Go element types are never equal). Verification: as in P-462 (one run for both).
