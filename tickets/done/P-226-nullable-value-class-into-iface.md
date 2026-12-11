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
- [x] the forms above print Kotlin's result for a null and a non-null `Label?`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Silently wrong, pre-existing. Prefer a direct deref (`if l == nil { nil } else { *l }` via a typed helper) over reflection.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../IrToGo.kt`: a box (`TypeMapper.isBoxed`: the `*Label` of a nullable value class, also a nullable enum) that goes where Go has an
  interface of the program or of a Go package (not `any`, which stays `rt.AnyOrNil`; not a type parameter) is `rt.BoxValue[Named](l)` (new `boxToIface` /
  `boxValueOf`): the value `Label`, whose methods have value receivers, or the nil interface for null, where it was `rt.IfaceOrNil[Named](l)` (the box). Sites:
  `exprAs` (locals, arguments, results, `if` / `when` / `try` branches, properties, lambda results, collection literals, vararg elements, and through `intrinsicArg`'s
  P-225 path `xs.add(l)`, `xs[i] = l`, `xs.set`, `xs.add(0, l)`, `m[k] = l`, `m.put`, `getOrDefault`, `contains`, `indexOf`, `remove`), `convertGo` (function adapters,
  `() -> Label?` as `() -> Named?`), `widenPart` (tuple components; was `rt.Widen[Named](rt.AnyOrNil(x))`, right but reflective). The way back, which assumed the box:
  the smart cast of an interface variable to `Label?` (`n = l`, then `n` is a `Label?`) was `rt.AsOrNilCast[*Label](n, "Label")` and is now
  `rt.AsPtrOrNilCast[Label](n, "Label")`; where the variable's own interface type is needed it is `n` itself (the P-222 rule of `exprAs`, extended to a box target).
  `n as Label?` / `n as? Label` (also of an `Any?`) were Go that did not vet (`rt.AsOrNilCast[Label]` / `rt.AsOrNil[Label]` as a `*Label`) and are now
  `rt.AsPtrOrNilCast[Label]` / `rt.AsPtrOrNil[Label]`, as for a primitive. `rt/iface.go`: new `BoxValue[I, T](p *T) I` (no reflection; `StructValue` now
  delegates to it, same body), table test `TestBoxValue`. A value class whose value is no Go scalar (`value class Ids(val xs: List<Int>) : Named`) works the same
  (`any(*p).(I)`), so no diagnostic is needed here; the spread of an `Array<Ids?>` stays P-224's diagnostic. Golden `nullable_value_class_into_iface` (null and
  non-null `Label?`: local, argument, `n is Label`, `n as Label`, interface call, result, branch, lambda, function adapter, tuple, property + set, reassigned local,
  `as Label?`, `as? Label`, smart cast back, `is Label?`, `Any?` round trip, `n == Label("a")`, list `add` / `[i] =` / `set` / `add(0, )` / `contains` / `indexOf` /
  `remove`, map `[k] =` / `put` / `getOrDefault`, list / array / map literals, vararg elements and spread; a list value class and a nullable enum, whose `m ==
  Color.GREEN` was `false` with the box; expected output written by hand from Kotlin's semantics).
- Deviations from ticket/spec (+ ADR link): none. Beyond the named forms (same hole): the cast and smart cast back to `Label?` (needed, the interface now holds the
  value) and `as? Label`; nullable enums.
- Findings / open questions added to docs/open-questions.md: Q575 resolved (moved to close_questions.md); Q578 (a value class over a class reference or a nullable
  type is `type W *Tag` with methods, Go that does not vet: `invalid receiver type W (pointer or interface type)`); Q579 (a `T = Ids?` of a value class over a list
  given to `Named?` is `rt.Widen[Named](t)`, which keeps the box of a non-scalar: `n is Ids` false, silently wrong, P-222 path).
- Verification (targeted only, owner rule): `./gradlew goldenTest -Pcase=nullable_value_class_into_iface`: PASS (`.go` written with `-PupdateGolden`, `gofmt -l`
  empty, vet stage clean, `//line` mapped); 35 neighbours one by one with `-PupdateGolden`, all PASS with no `.go` change: every golden or debug case with a value
  class or an enum implementing an interface in its `.kt`, or `rt.AsPtrOrNil*` / `rt.IfaceOrNil` / `rt.Widen[` in its `.go` (incl. `value_class`, `value_class_require`,
  `value_class_unsupported`, `map_data_class_keys`, `enums`, `enum_entry_bodies`, `casts`, `smart_casts_p13`, `nullable_smart_cast_final_class`,
  `reified_cast_primitive_operand`, `inline_member_generic_reified_safe_cast`, `type_param_into_iface`, `type_param_operand_erase`, `type_param_vararg_iface`,
  `nullable_ref_into_iface_collection`, `pair_widen_nested_components`, `vararg_any_box`, `vararg_spread_widen`, `vararg_spread_widen_unsupported`,
  `box_into_comparable_star`, `interfaces`, `top_level_iface_var`, `user_iterable_interfaces`); `./gradlew :compiler:backend:test` PASS;
  `(cd rt && gofmt -l . && go vet ./... && go test ./...)` PASS. Launcher sources have no value class and no enum with a supertype (gokt/ unaffected, not re-synced).
  Docs: `docs/dialect.md` and `../gokotlinDocs` (`guide/sealed-and-enums.mdx`, `decisions/interfaces.md`, `reference/agents.mdx`) edited; `pnpm run publish` left to
  the sentinel. Full gate by the sentinel.
