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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
