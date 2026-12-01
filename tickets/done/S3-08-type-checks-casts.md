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
- Date: 2026-12-01
- Summary: `Any` maps to `any` (`TypeMapper`). `is` / `!is` / `as` / `as?` take an `Any` or interface / open-class operand and a primitive, `Any`, or user class / interface target (`IrToGo.typeOperator`, `operatorTarget`). Explicit `as` is `rt.As[T](x, "T")` (panics with `rt.CCE`'s message), `as?` a primitive is `rt.AsPtrOrNil[T]` (`*T`). `if (a is T)` with a single test of a local `val` / parameter (also a conjunction without else, as nested ifs) narrows to the comma-ok temporary `if _t1, _t2 := a.(T); _t2 { ... }` (`whenStmt` / `guarded`). An untyped constant given to `Any` keeps its Go type (`int64(3)`). `rt/cast.go` (`CCE`, `As`, `AsPtrOrNil`) with table-driven `rt/cast_test.go`. Goldens: `casts`, `casts_cce` (.panic), `casts_unsupported` (.err, `is List<*>`), `inline_reified`. ADR-0005 records the `as` shape.
- Already delivered by S3-06 (not redone): `typeOperator()` for interface operands and user targets, `rt.Is` / `rt.AsOrNil` (`rt/iface.go`), the smart-cast assertion `x.(*T)`, the IMPLICIT_CAST of a boxed nullable (S3-09), and the inheritance golden shape.
- Deviations from ticket/spec (+ ADR link):
  - Criterion 1 names the narrowed variable `c`; the implementation uses a compiler temporary `_t<n>` (per DoD, and a Kotlin name could be shadowed by a local of the body). Temporaries are numbered above every `_t<n>` the function declares.
  - `as` emits `rt.As[T](x, "T")` instead of the bare `x.(T)` of spec 04 / ADR-0002: the ClassCastException message has to be built now. [ADR-0005](../../docs/adr/0005-casts.md). This changes the explicit `as` in the inheritance golden.
  - Golden change: `tests/golden/inheritance.go` changed in three lines, for the reasons above: line `if rt.Is[*Circle](s)` became `if _t2, _t3 := s.(*Circle); _t3` and `else if rt.Is[Square](s)` became `else if _, _t5 := s.(Square); _t5` (criterion 1, comma-ok narrowing of a single `is` test with an else), and `rt.FormatDouble(x.(Square).Side())` became `rt.FormatDouble(rt.As[Square](x, "Square").Side())` (ADR-0005). No other line of that golden changed.
  - Criterion 5 / `&&` with an else: the conjunction keeps `rt.Is` and the repeated assertion (Q101); only the conjunction without an else emits nested ifs.
  - `inline_reified`: `isT<String>(v)` is `rt.Is[string](v)` (an expression; the Go statement form `_, ok :=` needs a statement context). No helper of its own.
  - `TypeOperatorLowering.kt` was not created: the existing IrToGo path covers the operators, so no IR lowering was needed.
  - `is` against an `Int?` target, `as T?`, collections and enums stay unsupported (Q96). `(x as Any) is Int` with a `Int?` box is unsupported (Q103).
- Findings / open questions added to docs/open-questions.md: Q96 (updated), Q100 (failed `as` is a Go panic until S4), Q101 (comma-ok narrowing scope), Q102 (comparison of a smart-cast `Any`, same gap as Q99), Q103 (nullable box given to `Any`).
- Verification:
  - `mise exec -- ./gradlew check :stdlib:checkStdlib` → BUILD SUCCESSFUL, 80 passed (75 baseline plus `casts`, `casts_cce`, `casts_unsupported`, `inline_reified`, and `extensions` from S3-10); the `inheritance` golden updated as listed above. `casts` also covers a narrowed value read inside a lambda; a lambda numbers its temporaries after the enclosing function (no shadowing of a narrowed `_t`).
  - `mise exec -- ./gradlew :compiler:driver:test` → pass (LineCoverageTest now includes the new goldens).
  - gofmt and go vet run by the golden runner for each case: pass.
  - `(cd rt && gofmt -l . && go vet ./... && go test ./...)` → pass.
