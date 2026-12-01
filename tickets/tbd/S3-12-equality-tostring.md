# S3-12 · Equality, `hashCode`, `toString` (D20)

| Field | Value |
|---|---|
| Stage / WP | S3.12 (plan) |
| Depends on | S3-01 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#equality--tostring-s3-12-d20 |

## Goal
Implement D20 equality and `toString` rules for primitives, strings, classes and nullables.

## Scope
- in: `==`/`!=` -> Go `==` for primitives and strings; class types with `equals` -> `rt.Equals(a, b)` (nil-safe, calls `a.Equals(b)`); classes without `equals` -> pointer identity; `===`/`!==` -> pointer `==`; `Any` operands via `rt.Equals` on `any`; nullable primitives by value; user `override fun equals/hashCode/toString` -> `Equals(any) bool`, `HashCode() int`, `String() string`; `"$obj"`/`toString()` -> `.String()` (`fmt.Stringer`), default `ClassName@hash` only when asked explicitly (documented); `println(obj)` uses `String()`.
- out: data-class generation (S3-02); `Map`/`Set` keys of class type (see question below; S2-03); `Comparable` (S3-11).

## Deliverables
- `tests/golden/equality.kt` + `.out` + `.go` (new) – user equals/hashCode, `==` vs `===`, null equals, Any equality, toString in templates
- `rt/equals.go` (new) – `Equals(a, b any) bool`, `ToString(v any) string`; `rt/equals_test.go` (`go test ./...` in rt/)
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/EqualityLowering.kt` (new) – chooses direct `==` vs `rt.Equals` vs method call from static types
- `docs/dialect.md` – "Equality and toString"

## Acceptance criteria
- [ ] `"a" == "a"` and `1 == 1` emit raw `==`, no `rt` call (`.go` check)
- [ ] `class P(val x: Int) { override fun equals(o: Any?) = o is P && o.x == x }`; `P(1) == P(1)` true, `P(1) === P(1)` false
- [ ] `null == null` true, `P(1) == null` false without nil-deref panic
- [ ] `"$p"` and `p.toString()` call `String()`; class without `toString` emits no `String()` (generated method sets stay minimal)
- [ ] `rt.Equals` unit tests cover nil, mixed int/int64, pointer, Equaler
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Static-type driven: only fall back to dynamic `rt.Equals` for `Any`/interface operands, to keep output readable.
- Go `==` on interface values holding uncomparable types (slices) panics at runtime: `rt.Equals` must guard.
- Float `==`: IEEE (NaN != NaN) for primitives, differs from boxed Kotlin; document.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
