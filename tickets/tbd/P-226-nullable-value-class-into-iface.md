# P-226 · A nullable value class given to an interface keeps the box (found in P-225)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-225, Q575) |
| Depends on | P-225 |
| Route | major |
| Spec | `IrToGo.exprAs` / `convertGo` / `widenPart` (`rt.IfaceOrNil`, S3-05), `rt.Widen` (P-222); docs/dialect.md (value classes, interfaces) |

## Goal
A `l: Label?` (`value class Label(val s: String) : Named`, Go box `*Label`) that goes where Kotlin expects `Named?` holds the value `Label` (or the nil interface for null), so `n is Label` / `n as Label` work as in Kotlin.

## Scope
- in: `val n: Named? = l`, an argument `takeNamed(l)`, a result, `xs.add(l)` of a `MutableList<Named?>`, `m["k"] = l`, a list literal element; `n is Label` prints `true`, `n as Label` works, null stays the nil interface.
- out: a `T = Label?` (P-222, `rt.Widen` already right); a non-null `Label` (already right).

## Deliverables
- `compiler/backend` (a boxed value class source into an interface: the value or the nil interface, e.g. `rt.Widen[I]` / an `rt.AnyOrNil`-like helper, in `exprAs`, `convertGo`, `widenPart`, the P-225 `nilRefToIface` path); golden case (output)

## Acceptance criteria
- [ ] the forms above print Kotlin's result for a null and a non-null `Label?`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Silently wrong, pre-existing. Prefer a direct deref (`if l == nil { nil } else { *l }` via a typed helper) over reflection.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
