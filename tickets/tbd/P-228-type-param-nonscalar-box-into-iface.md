# P-228 · A `T` holding the box of a non-scalar value class keeps the box in an interface (found in P-226)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-226, Q579) |
| Depends on | P-226 |
| Route | major |
| Spec | `rt.Widen` (`isScalarKind`, P-222), `rt.BoxValue` (P-226), `IrToGo.spreadSlice` (P-224 diagnostic for non-scalar boxes) |

## Goal
`fun <T : Named?> gen(t: T) = takeNamed(t)` with `T = Ids?` (`value class Ids(val xs: List<Int>) : Named`) gives `takeNamed` the value `Ids`, so `n is Ids` is `true` as in Kotlin.

## Scope
- in: `rt.Widen` into an interface unwraps the box of any named value class whose value type implements the target, not only scalar kinds; the same for `rt.WidenList` (and so the P-224 spread diagnostic for non-scalar boxes can go).
- out: a value class over a class reference (Q578, vet error).

## Acceptance criteria
- [ ] `gen<Ids?>(Ids(listOf(1)))` makes `n is Ids` true, `gen<Ids?>(null)` gives null; a spread of `Array<Ids?>` into `vararg Named?` compiles and is right
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Silently wrong, pre-existing. Keep the cost of `rt.Widen` on class pointers (P-222 benchmark) unchanged.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
