# S3-02 · Data classes

| Field | Value |
|---|---|
| Stage / WP | S3.2 (plan) |
| Depends on | S3-01, S3-12 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#equality--tostring-s3-12-d20 |

## Goal
Generate `Equals`, `HashCode`, `String`, `Copy` and inlined `componentN` for data classes.

## Scope
- in: `data class` with primary-ctor properties; generated `Equals(other any) bool`, `HashCode() int`, `String() string` (`Point(x=1, y=2)`), `Copy` with default args (named args per S1-06), destructuring `val (a, b) = p` inlined to field reads.
- in: explicit user `toString`/`equals`/`hashCode` in the body suppress generation of that member.
- out: `Pair`/`Triple` and `to` (S2-08); `@GoTag` (S5-09); data `object` / data inheritance (S3-06 rules apply, not data-specific).
- out: export-to-Go API stability (S6).

## Deliverables
- `tests/golden/data_class.kt` + `.out` + `.go` (new) – equals, toString, copy, destructuring, nested data class, nullable fields
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/DataClassLowering.kt` (new) – synthesises members from IR `DataClassMembersGenerator` output (fir2ir already produces equals/hashCode/toString/copy/componentN bodies; map them rather than reinvent)
- `rt/hash.go` (new) – `rt.HashInt`, `rt.HashString`, `rt.HashCombine`; `rt/hash_test.go` (`go test ./...` in rt/)
- `docs/dialect.md` – "Data classes"

## Acceptance criteria
- [ ] `data class P(val x: Int, val y: Int)`: `println(P(1,2))` prints `P(x=1, y=2)`; `P(1,2) == P(1,2)` is true, `===` is false
- [ ] `p.copy(y = 5)` returns a new `*P` (original unchanged)
- [ ] nullable fields (`String?`, `Int?`) compare by value, not pointer address, and print `null`
- [ ] nested data class fields use their `Equals`/`String`
- [ ] user-declared `toString` wins over generated one
- [ ] `rt` hash helpers covered by Go unit tests
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Nullable primitives are `*int`: generated Equals must dereference (S3-09 helper `rt.EqPtr`), else pointer identity bug.
- Float fields: Kotlin data equals uses `compareTo`-style semantics for Double (NaN == NaN); decide and document in dialect.md.
- `HashCode` is only for user calls and D21 says identity semantics are not guaranteed.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `data class` is a final struct; fir2ir's `equals` / `hashCode` / `toString` / `copy` members go through the method path of `ClassCodegen` (no new body writer). `DataClassLowering` (new, after `ClassLowering`) gives the generated members and their statements the class position, replaces `componentN()` calls by field reads (`p.X`) and drops the `componentN` members. `TypeMapper` maps a data class as any final class (it was excluded by `isData`). `IrToGo` accepts `this === other` with `other: Any?` for a non-null class reference. `Operators` maps `hashCode()` of primitives and `String` to the `rt` helpers (`rt/hash.go`, with `rt/hash_test.go`), and a nullable receiver of `hashCode` is read with `rt.Deref`. `ClassLowering` elides the `<destruct>` temporary of `val (a, b) = p` in a function body as it already did for `<receiver>`. Golden `data_class` (`.kt`, `.out`, `.go`, in `LineCoverageTest`).
- Deviations from ticket/spec (+ ADR link): `rt.HashCombine` exists and is tested, but generated `hashCode` keeps the Kotlin arithmetic (`result*31 + h`) from fir2ir (Q118). A `Double` / `Float` field compares with Go's `==`, not Kotlin's `compareTo` (NaN, signed zero) (Q117, documented in dialect.md). The `data class` examples in `inheritance_unsupported` and `classes_unsupported` goldens and in `DriverTest` were removed or replaced by a plain class / annotation class, the same way S3-07 did.
- Findings / open questions added to docs/open-questions.md: Q117, Q118
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=data_class` PASS; `mise exec -- ./gradlew check :stdlib:checkStdlib` 92 passed, 0 failed (BUILD SUCCESSFUL); `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` clean.
