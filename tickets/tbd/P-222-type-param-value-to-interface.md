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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
