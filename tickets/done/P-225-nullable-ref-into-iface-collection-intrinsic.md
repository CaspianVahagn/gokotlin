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
- [x] list `add`, list `set`/`[i] =`, map `[k] =` / `put`, set `add` of a null `Tag?` into a `Named?` element: `takeNamed` prints `null`; a non-null one `named`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Silently wrong, pre-existing. Check other intrinsics with an element parameter (`addAll` of single values, `getOrPut` default, `fill`).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `IrToGo.intrinsicArg` (compiler/backend) converts the element given to an intrinsic whose parameter is a type parameter of the collection also when
  the argument is a nullable class reference (a Go pointer, not a collection) and the substituted element type is an interface of the program or of a Go package
  (new `nilRefToIface`, next to `typeParamToIface`): the value goes through `exprAs`, which gives `rt.IfaceOrNil[Named](t)` as for a local or an argument. Covers
  `xs.add(t)`, `xs[i] = t` / `xs.set(i, t)`, `xs.add(0, t)` (was `slices.Insert(xs, 0, t)`, Go that did not vet: `[]Named` does not satisfy `~[]E` with `E = *Tag`),
  `m[k] = t`, `m.put(k, t)`, `m.getOrDefault(k, t)`, and the lookups `xs.contains(t)`, `xs.indexOf(t)`, `xs.lastIndexOf(t)`, `xs.remove(t)` (a null `t` now finds a
  null element). `addAll(listOf(t))` (list literal), `getOrPut(k) { t }` (lambda result), `arr[i] = t` / `arr.set(i, t)` and `Array.fill(t)` (inlined local) were
  already right and are in the golden. Golden `nullable_ref_into_iface_collection` (interface `Named?` and open class `Shape?` elements, null and non-null; expected
  output written by hand from Kotlin's semantics).
- Deviations from ticket/spec (+ ADR link): set `add` is not a case: a `MutableSet<Named?>` (a nullable class key) is the P-18 diagnostic ("a nullable key is a Go
  pointer"), not silently wrong; a `MutableSet<Any?>` was already covered by P-203. `fill` of a `MutableList` and `ArrayDeque` do not exist in the gokotlin stdlib.
- Findings / open questions added to docs/open-questions.md: Q572 resolved (moved to close_questions.md); Q575 (a nullable value class `Label?`, the box `*Label`,
  given to a `Named?` local / argument / collection element is stored as the box, so `n is Label` is false).
- Verification (targeted only, owner rule): `./gradlew goldenTest -Pcase=nullable_ref_into_iface_collection`: PASS (`.go` written with `-PupdateGolden`, `gofmt -l`
  empty, vet stage clean, `//line` mapped); 53 neighbours one by one, all PASS with no `.go` change: every golden whose `.kt` has a `MutableList` / `MutableMap`
  and an interface, open class or exception (incl. `type_param_into_iface`, `type_param_value_to_any`, `generics*`, `go_iface_*`, `interfaces*`, `exceptions*`,
  `list_remove_equality`, `nullable_list_add_value`, `map_nullable_value_from_tuple`), plus `nullable_collections`, `box_into_comparable_star` and
  `widen_nullable_primitive_*`; `./gradlew :compiler:backend:test` PASS. Full gate and docs-site publish left to the sentinel.
