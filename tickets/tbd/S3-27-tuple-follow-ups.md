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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
