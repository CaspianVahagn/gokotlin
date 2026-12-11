# P-222 · A value of a type parameter given to an interface type keeps a typed nil; a `List<T : Any>` widened to `List<Any>` keeps a box (found in P-219)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-219, Q569) |
| Depends on | P-219 |
| Route | major |
| Spec | `IrToGo.exprAs` / `convertGo` (the nil interface of a nullable class reference, `rt.IfaceOrNil`, S3-05), `rt.WidenList` / `rt.Widen`; docs/dialect.md (P-218, P-219) |

## Goal
A value `t: T` that goes where Kotlin expects an interface of the program (`Named?`) is null there when `t` is null; a list of a `T` widened to `List<Any>` holds Kotlin's `Any` of each element.

## Scope
- in: `interface Named; class Tag : Named; fun takeNamed(n: Named?) = if (n == null) "null" else "named"; fun <T : Named?> namedArg(t: T) = takeNamed(t)` prints `named`
  for `namedArg<Tag?>(null)` (Kotlin `null`): Go passes the typed nil `(*Tag)(nil)` of `T = *Tag` into the interface `Named`, which is not `== nil`. The same for a local
  `val n: Named? = t` (and presumably a result, a property, a collection element). P-219 erases a `T` only where the Go type is `any`.
- in: `fun <T : Any> widen(xs: List<T>): List<Any> = xs` (`rt.WidenList[any]`, admitted by `typeParamWidens` because the bounds are not nullable) called with the
  `List<U & Any>` of a `U = Int?` (`fun <U> viaDnn(u: U) = if (u != null) takeAnyN(widen(listOf(u))[0]) else "null"`): the element is the box `*int`, `takeAnyN` prints
  `other` for `viaDnn<Int?>(1)` (Kotlin `int`); `rt.Widen[any]` keeps a box. Both verified 2026-12-11 (scratch golden, P-219).
- out: a `T` given to `Any` / `Any?` (P-219).

## Deliverables
- `compiler/backend` (a `T` that may be a typed nil given to an interface: the nil interface for nil, e.g. `rt.Widen[Named](t)` or an `rt.IfaceOrNil` over a type
  parameter; `typeParamWidens` / `rt.WidenList` for a `T : Any` whose argument may be the box of a `U & Any`); golden case (output)

## Acceptance criteria
- [ ] `namedArg<Tag?>(null)` prints `null`, `namedArg<Tag?>(Tag())` `named`; `viaDnn<Int?>(1)` prints `int`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
A class-bounded `T` (`T : Shape`, `Shape` a class of the program) needs no conversion (never nil, never a box: P-218 `erasesOperand`). Watch the cost: the conversion
uses reflection or an `any` round trip.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../IrToGo.kt`: a value of a type parameter that may be a typed nil or a box (P-218's `erasesOperand`) that goes where Go has an
  interface of the program or of a Go package (`TypeMapper.isInterface`, not `any`, not another type parameter: `typeParamToIface`) is `rt.Widen[I](t)` (`ifaceOf`):
  `exprAs` (arguments of user functions, constructors and Go functions, locals, results, lambda results, `if` / `when` / `try` branches, properties, collection
  literal elements), `convertGo` (function adapters, `() -> T` as `() -> Named?`), `intrinsicArg` (`xs.add(t)`, `m["k"] = t`, `m.put(k, t)` of a
  `MutableList<Named?>` / `MutableMap<String, Named?>`); tuple components already went through `rt.Widen` (`widenPart`, `rt.WidenPair`). The smart cast of an
  interface or `Any?` variable back to such a `T` (`n = t`, then `n` is a `T`) is `rt.Widen[T](n)` (`typeOperator`; the assertion `n.(T)` panicked on the nil
  interface and on the value of a box, also for P-219's `rt.Erase` into `Any?`), and where the use takes the variable's own Go interface type (`takeNamed(n)`)
  the cast is dropped (`exprAs`). A `T` bounded by a non-null class of the program stays `t`. `rt/tuples.go` `Widen`: where the target is an interface type
  (`any(zero) == nil`), a box whose value is of that interface (`*int` into `any`, the `*Label` of a value class into `Named`) is its value and an Opt its
  value; the box of a type whose methods are on the pointer only stays the pointer. This fixes `rt.WidenList[any]` of a `List<T : Any>` that
  holds the boxes of a `U & Any` (and `rt.WidenPair`, `rt.WidenIterable`, `rt.WidenIterator` into an interface). Table test `TestWidenToInterface`.
- Golden changes: new `type_param_into_iface` (the ticket's `namedArg` / `viaDnn` plus null, a class, the box of a value class implementing the interface,
  `T = Named?`; local, result, constructor + property set, list literal, `add` / `set` / `put`, `if` / `when` / `try` branches, lambda, function adapter, tuple
  widening, reassigned local, generic class member, open class as the interface, class bound (stays `t`), non-null interface bound via `U & Any`, legacy `T?`
  next to `List<T?>`, a `T?` (`rt.Opt`) parameter into the interface, the smart cast back to `T` after `n = t` for an interface and for `Any?`, `Throwable?`, a `T`
  passed on as another type parameter; expected output written by hand from Kotlin's semantics). No other golden `.go` changed.
- Cost (go test -bench, scratch, Go 1.26 amd64, before / after): `rt.Widen[Named](t)` of a class pointer 11 / 18 ns (Go's own conversion 0.6 ns), of a typed
  nil 6 / 6 ns; `rt.Widen[any]` of a class pointer 6 / 11 ns (also every element of `rt.WidenList[Shape]` of a `List<Circle>`: the `reflect.Type.Elem()` of
  the box test), of an `int` 33 / 35 ns, of a box 6 ns keeping the box / 76 ns giving the value (one allocation). The emitter adds `rt.Widen` only for a `T` that
  is not class-bounded going into an interface (a `T : Named` included: a value class may implement `Named`).
- Deviations from ticket/spec (+ ADR link): none. Beyond the named forms (same hole): the smart cast of the variable back to `T`, also for P-219's `Any?`.
- Findings / open questions added to docs/open-questions.md: Q569 resolved (moved to close_questions.md); Q571 (an `rt.Opt` given as an interface-bounded
  `T` does not compile), Q572 (a nullable class, not a `T`, given to `add` / `set` of a `MutableList<Named?>` keeps the typed nil), Q573 (a `T` as a
  `vararg ns: Named?` element keeps the typed nil, `callArgs`, after P-221), Q574 (`List<T>` of a nullable-bounded `T` as `List<Any?>` could now be admitted).
- Verification (targeted only, owner rule): `./gradlew goldenTest -Pcase=type_param_into_iface`: PASS (`.go` written with `-PupdateGolden`, `.out` unchanged by
  it, `gofmt -l` / `go vet` clean); neighbours one by one, all PASS with no `.go` change: every golden or debug case with a generic declaration in its `.kt` or
  `rt.Widen` / `rt.Erase` / an assertion to a type parameter in its `.go` (64 cases, incl. `type_param_operand_erase`, `type_param_value_to_any`,
  `generics_list_widening`, `stdlib_iterable_widening`, `user_iterable_widening`, `pair_widen_*`, `user_iterator_widening`), plus `widen_nullable_primitive_list`
  / `_map` / `_set`, `box_into_comparable_star`, `function_type_widening`, `pair_equals_widened`, `interfaces`, `interfaces_props`, `nullable_collections`,
  `go_iface_open`, `go_iface_result`, `collection_widen_unsupported`; every golden with `rt.Widen` in its `.go` re-run after the last rt change;
  `./gradlew :compiler:backend:test` PASS; `./gradlew :stdlib:checkStdlib` PASS; `./gradlew e2eTest -Pcase=go_value_structs` (an `rt.WidenList` into a Go
  interface) PASS; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` PASS; `./gradlew launcherSync`: `gokt/` and `launcher/` unchanged. Full gate, the
  other e2e cases and the docs site not run / not edited (brief: the docs-site edits are in the report).
