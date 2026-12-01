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
- Date: 2026-12-01
- Summary: `==` of references is decided by static types: primitives, `String` and `Boolean` raw `==`; a class without `equals` pointer `==`; a class with `equals` `rt.Equals(a, b)` (non-null) or `rt.EqualsRef(a, b)` (nullable); `Any` and interface operands `rt.Equals`; `null == null` is `true`. User overrides of `equals`, `hashCode`, `toString` are `Equals(any) bool`, `HashCode() int`, `String() string` (virtual in open classes, ADR-0002). `"$c"`, `println(c)`, `c.toString()` of a class with `toString` is `c.String()`; `"$x"` / `println(x)` of `Any` or an interface is `rt.ToString(x)`. `x.equals(y)` of `Any` or of a class without an override is `rt.Equals`. Code: `rt/equals.go` (`Equaler`, `Equals`, `EqualsRef`, `ToString`), `rt/equals_test.go`; `codegen/StdlibMembers.kt` (new: the `Any` / `Comparable` overrides and their Go names), `GoNames.nameMembers`, `ClassCodegen` (overrides allowed, `anyMemberCall`, `hasEquals`, `hasToString`, enum `toString` check), `IrToGo` (`operator` equality through `referenceEquality`, `anyCall`, `objectText`, template and `argFor` routing). Golden `equality` (`.kt`, `.out`, `.go`).
- Deviations from ticket/spec (+ ADR link):
  - `lower/EqualityLowering.kt` not created: the choice is a function of the static types and is made where the expression is printed (`IrToGo.referenceEquality`); an IR pass would only have moved it. No ADR: the spec table is implemented as written.
  - `rt.EqualsRef` added (nil-safe comparison of nullable class references; a typed nil pointer is null in `rt.Equals` too).
  - The default `toString()` / `hashCode()` of a class without an override is reported unsupported (as the brief asks); `rt.ToString` of such an instance inside an `Any` prints `Name@address` (Q107).
  - `hashCode()` of `Any` and `toString` overrides of enums are unsupported (Q108, Q109; ticket S3-20).
  - Floats: `==` is IEEE, `rt.Equals` too (Q105).
  - `Any` / `Any?` in templates and `println` now go through `rt.ToString` (was `fmt.Sprint` / a bare argument): a `Double` in an `Any` prints `5.0`, a null `Any?` prints `null`. No existing golden changed.
  - An object's type maps to `*Name` (`TypeMapper.classType`), needed by the type switch of S3-07.
- Findings / open questions added to docs/open-questions.md: Q105, Q107, Q108, Q109 (Q106 is S3-11's)
- Verification:
  - `mise exec -- ./gradlew check :stdlib:checkStdlib` -> BUILD SUCCESSFUL (goldenTest 85 passed, 0 failed; LineCoverageTest and DriverTest pass)
  - `mise exec -- ./gradlew goldenTest -Pcase=equality` -> pass (stdout, gofmt, vet)
  - `mise exec -- ./gradlew goldenTest -Pcase=classes_unsupported` -> pass (updated `.err`)
  - `(cd rt && gofmt -l . && go vet ./... && go test ./...)` -> pass
