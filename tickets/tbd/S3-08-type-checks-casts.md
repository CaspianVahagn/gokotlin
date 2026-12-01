# S3-08 · `is`/`!is`/`as`/`as?`, smart casts

| Field | Value |
|---|---|
| Stage / WP | S3.8 (plan) |
| Depends on | S3-05 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#constraints |

## Goal
Compile type tests and casts to Go type assertions, and smart casts to narrowed temporaries.

## Scope
- in: `x is T` -> `_, ok := x.(T)`; `as` -> `x.(T)` failing with `ClassCastException` (S4-03 conversion of runtime panic); `as?` -> comma-ok form yielding nil; `!is`; smart casts in `if`, `&&`, `while`, `when`; `is` against final class = `*T`, against interface = interface type, against primitives from `Any` = `int`, `string` etc., `is List<*>` (erased) -> best effort `[]any` unsupported diagnostic.
- in (moved from S2-01): `inline fun <reified T> isT(x: Any) = x is T` called as `isT<String>(v)` becomes `_, ok := v.(string)`-style check with no helper (golden `inline_reified`); the inliner already substitutes reified type arguments, only `Any` and the type operators are missing
- out: `is` on generic type arguments / reified (S2-01, S3-13 limits); `when` type switch skeleton (S1-03; sealed S3-07).

## Deliverables
- `tests/golden/casts.kt` + `.out` + `.go` (new) – is/as/as?, smart cast in condition chain, `Any` holding Int/String
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/TypeOperatorLowering.kt` (new) – `IrTypeOperatorCall` (INSTANCEOF, CAST, SAFE_CAST, NOT_INSTANCEOF, IMPLICIT_CAST)
- `rt/cast.go` (new) – `rt.CCE(from, to string)` builds the ClassCastException message; `rt/cast_test.go`
- `docs/dialect.md` – "Casts"

## Acceptance criteria
- [ ] `if (a is Circle) a.r` emits a comma-ok assertion with a narrowed name usable in the branch
- [ ] `val c = a as Circle` on wrong type throws `ClassCastException` catchable by `catch (e: ClassCastException)` (golden with S4-02 once available; until then `.panic` case)
- [ ] `a as? Circle` yields `nil` on mismatch; `as? Int` from `Any` yields `*int`
- [ ] `(x as Any) is Int` for value `3` is true; for `3L` false (int vs int64 distinct)
- [ ] smart cast of a `var` captured by lambda is rejected by frontend (no extra work); smart cast on `&&` chain emits nested ifs readably
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Value-vs-pointer: `Any` holding a Go `int` asserts `.(int)`; nullable `Int?` stored in `Any` is `*int` -> assertion target differs (document).
- Typed-nil: `x as? Circle` result stored into interface must be nil-checked before conversion.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
