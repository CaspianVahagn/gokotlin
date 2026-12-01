# S3-27 · Pair / Triple follow-ups: variance, type tests, literal destructuring

| Field | Value |
|---|---|
| Stage / WP | S2.6 follow-up (plan) |
| Depends on | S2-08 |
| Route | drone |
| Spec | docs/adr/0007-pair-triple-in-rt.md |

## Goal
Close the gaps S2-08 left (Q125): `Pair<Int, Dog>` used as `Pair<Any, Animal>`, `x is Pair<*, *>`, `hashCode()` of a tuple through `Any`, and `val (a, b) = 1 to "x"` without the pair.

## Scope
- in: a conversion where a tuple is assigned to a tuple type with other (wider) type arguments; `is Pair<*, *>` as a type assertion on `*rt.Pair[...]`; `hashCode` in `rt.HashAny`-based calls; a literal pair destructured directly (`a := 1; b := "x"`)
- out: `Pair` as a map key (Q11)

## Deliverables
- `compiler/backend/.../IrToGo.kt`, `TypeMapper.kt` – the cases above
- `tests/golden/pairs_variance.kt` + `.out` + `.go` (new)

## Acceptance criteria
- [ ] a `Pair<Int, Dog>` is accepted where `Pair<Any, Animal>` is expected, or reported with a clear diagnostic
- [ ] `is Pair<*, *>` works on an `Any`
- [ ] `./gradlew goldenTest` green incl. new case
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Go generics are invariant (ADR-0007). A conversion would copy the tuple (they are immutable, so that is safe).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->

## Completion note
- Date: 2026-12-01
- Summary: (1) variance: a tuple of other type arguments where a tuple is expected (an argument, a declared variable, a return) is copied by
  `rt.WidenPair[A2, B2](p)` / `rt.WidenTriple` (`IrToGo.exprAs` -> `tupleWiden`; `Widen[T]` keeps nil as nil, rt/tuples.go). (2) `x is Pair<*, *>` /
  `Triple<*, *, *>` (and `!is`, and the nullable form) is `rt.IsPair(x)` / `rt.IsTriple(x)`: an unexported marker method on the tuples, the
  test of the class (Kotlin erases the arguments too; `IrToGo.operator`-level branch before the erased-type check). (3) `hashCode()` of a pair
  through `Any` is `rt.HashCode` (S3-20), already working, now in the golden. (4) `val (a, b) = 1 to "x"` makes no pair: new lowering
  `lower/DestructuringLowering.kt` (before `ReturnableBlocks`) gives the components the arguments, unless a later argument reads a name that a
  component declares. The destructuring goldens changed (`destructuring.go`: `a := 1`, `b := "x"`, the `_tN` renumbered).
- Deviations from ticket/spec (+ ADR link): a `Pair<Int, Dog>` is copied, not "accepted" (Go generics are invariant, ADR-0007); a tuple cast
  `x as Pair<*, *>` stays reported (Q139). `Pair` as a map key stays out of scope (Q11).
- Findings / open questions added to docs/open-questions.md: Q125 resolved except the cast; Q139 (the cast).
- Verification: `mise exec -- ./gradlew check :stdlib:checkStdlib` BUILD SUCCESSFUL (119 goldens, incl. `pairs_variance` and the updated
  `destructuring`); `cd rt && gofmt -l . && go vet ./... && go test -race ./...` green.
