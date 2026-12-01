# S3-07 · Sealed classes/interfaces + exhaustive `when`

| Field | Value |
|---|---|
| Stage / WP | S3.7 (plan) |
| Depends on | S3-06, S3-08 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#sealed--when-s3-07 |

## Goal
Lower sealed hierarchies to a Go interface with an unexported marker method and `when` over them to type switches.

## Scope
- in: `sealed interface`/`sealed class` with data classes, objects, plain classes as subtypes; marker method `isExpr()`; `when (e) { is A -> ...; is B -> ... }` as statement and expression -> `switch v := e.(type)`; exhaustive without `else` (default branch `panic(rt.Unreachable())` emitted only if the Go compiler needs a return).
- in: nested sealed hierarchies; sealed `object` subtype in `when` (`Expr.Nil ->` pointer equality case).
- out: cross-package sealed (frontend rule: same package/module); `when` guard conditions (not Kotlin 2.4 stable? record in open-questions if used).
- out: exhaustive `when` over enums (S3-04).

## Deliverables
- `tests/golden/sealed.kt` + `.out` + `.go` (new) – expression evaluator over `Num/Add/Neg`, sealed class with common state, object subtype, nested sealed
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/SealedLowering.kt` (new) – marker method generation
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/WhenTypeSwitch.kt` (new) – extends S1-03 skeleton for `is` branches with smart-cast variable binding
- `docs/dialect.md` – "Sealed types"

## Acceptance criteria
- [ ] `sealed interface Expr; data class Num(val v: Int): Expr` emits `type Expr interface { isExpr() }` and `func (*Num) isExpr() {}`
- [ ] `when (e) { is Num -> e.v; is Add -> ... }` emits `switch e := e.(type)` with `case *Num:` bodies using the narrowed `e`
- [ ] expression-bodied exhaustive `when` returning a value compiles with no `else` and passes `go vet`
- [ ] sealed object subtype handled; branch order preserved
- [ ] adding a new subtype without updating a `when` is a Kotlin frontend error (not our job; verify test exists in frontend-diagnostics test)
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Sealed class with state (not interface) combines S3-06 embedding and the marker method on the base struct.
- Pitfall: `case *Num` on a nil interface value never matches; Kotlin subject is non-null so fine, but nullable subject needs nil case first.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: a `sealed interface` is a Go interface with the unexported marker method (`isExpr()`); every final class or object in its hierarchy has the marker method (`func (n *Num) isExpr() {}`), and a class under an open class gets it from the base struct (promoted). A `sealed class` is an open class (ADR-0002 machinery) that is abstract for construction (`Expr` interface, `ExprBase` struct). A `when` over type tests or object tests is a type switch `switch e := e.(type)` with the narrowed `e` in single-type branches; the binding is declared only when a branch reads it. The synthetic `else` of an exhaustive sealed `when` is dropped (`WhenLowering.exhaustiveSealed`); a type switch that ends a function with a result gets `default: panic(rt.Unreachable())` (`IrToGo.terminate`). Code: `ClassCodegen` (`sealedMarkers`, `sealedInterfaces`, marker in `declareInterface`, `TypeMapper.isOpenClass` includes sealed classes), `WhenLowering` (`typeTests` for objects, `exhaustiveSealed`, `covers`), `IrToGo.typeSwitchStmt`, `rt/when.go` (`Unreachable`), `TypeMapper.classType` (objects are `*Name`), `GoNames` (marker reservation). Goldens `sealed` (`.kt`, `.out`, `.go`), `sealed_open` (open class and sealed class in a hierarchy), `sealed_missing` (`.err`, the frontend's exhaustiveness error for acceptance 5).
- Deviations from ticket/spec (+ ADR link):
  - `lower/SealedLowering.kt` and `lower/WhenTypeSwitch.kt` not created: the markers are declarations of `ClassCodegen`, the type switch is `IrToGo.typeSwitchStmt` on the S1-03 skeleton, and the synthetic `else` is dropped in `WhenLowering`. No ADR: ADR-0002 already defines the marker.
  - Data classes are not used (S3-02 not done): the golden uses plain classes and objects.
  - Acceptance 5: there is no frontend-diagnostics unit test; the `sealed_missing` golden (`.err`) records the frontend's error instead.
  - An object subtype is the case `*Name` (`case *nil_:` for `Nil`: the Go name of a predeclared `nil` is escaped, D22). The pointer-equality alternative was not chosen.
  - A sealed class's constructor does not produce a `New` function (abstract for construction).
- Changed existing goldens (reason: S3-07 makes these constructs supported):
  - `tests/golden/inheritance_unsupported.kt` and `.err`: the unsupported example `sealed class Closed` is now `data class Closed(val n: Int)` (reported as S3-02).
  - `tests/golden/objects_unsupported.kt` and `.err`: the line `val c = Child` and its diagnostic are removed (an object type is now mapped to `*Child`).
  - `compiler/driver/src/test/kotlin/gokotlin/driver/DriverTest.kt`: the unsupported example `sealed class A` is `data class A`.
- Findings / open questions added to docs/open-questions.md: Q110 (a type test of a final-class value is unsupported, as in S3-08; ticket S3-21)
- Verification:
  - `mise exec -- ./gradlew check :stdlib:checkStdlib` -> BUILD SUCCESSFUL (goldenTest 85 passed, 0 failed; LineCoverageTest, DriverTest pass)
  - `mise exec -- ./gradlew goldenTest -Pcase=sealed` / `sealed_open` / `sealed_missing` / `inheritance_unsupported` / `objects_unsupported` -> pass
  - gofmt and go vet of the generated `sealed.go`, `sealed_open.go` -> clean (part of the golden run)
