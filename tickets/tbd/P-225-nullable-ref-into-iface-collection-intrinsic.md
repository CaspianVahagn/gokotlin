# P-225 · A nullable class reference given to `add` / `set` of a collection of an interface keeps the typed nil (found in P-222)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-222, Q572) |
| Depends on | P-222 |
| Route | major |
| Spec | `IrToGo.intrinsicArg` (P-203 condition), `rt.IfaceOrNil` (S3-05); docs/dialect.md (casts: a nullable class reference into an interface is the nil interface for null) |

## Goal
A `t: Tag?` (not a type parameter) given to `xs.add(t)` of a `MutableList<Named?>`, `m["k"] = t` / `m.put("k", t)` of a `MutableMap<String, Named?>` is the nil interface for null, as a local, an argument and a list literal already are.

## Scope
- in: `val xs = mutableListOf<Named?>(); val t: Tag? = null; xs.add(t); takeNamed(xs[0])` prints `null` (today `named`: `(*Tag)(nil)` in the interface). Same for map set / put, and a set `add`.
- out: a type-parameter value (P-222, already `rt.Widen`); spreads (P-224).

## Deliverables
- `compiler/backend` (`intrinsicArg`: convert where the element's Go type is an interface, not only `any`; Q572 suggests `isGoAny(to)` → `|| isInterface(to)`); golden case (output)

## Acceptance criteria
- [ ] list `add`, list `set`/`[i] =`, map `[k] =` / `put`, set `add` of a null `Tag?` into a `Named?` element: `takeNamed` prints `null`; a non-null one `named`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Silently wrong, pre-existing. Check other intrinsics with an element parameter (`addAll` of single values, `getOrPut` default, `fill`).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
