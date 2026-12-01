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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
