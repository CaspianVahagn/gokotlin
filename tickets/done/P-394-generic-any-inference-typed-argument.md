# P-394 · Typed non-interface argument where a Go generic infers `any` (Q945)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta) |
| Depends on | P-393 |
| Route | major |
| Spec | docs/dialect.md#generics |

## Goal
A value whose Go type is not an interface (a `Long` local, a `*Circle`, a typed constant) passed where a Go generic function's type parameter is `any` (inferred from another argument, or given explicitly in Kotlin) builds and behaves as Kotlin.

## Scope
- in: user generics (`fun <T> addTo(xs: MutableList<T>, v: T)` called as `addTo(xs, l)` / `addTo(xs, 4L)` / `addTo<Any>(xs, 1.5f)` with `xs: MutableList<Any>`); intrinsic templates that call Go package generics (`xs.add(0, l)` → `slices.Insert`, `l in xs`, `xs.indexOf(l)`, `xs.remove(l)`, `m.getOrDefault(k, l)`).
- out: constants of non-default type in `any` slots (P-393, done).

## Deliverables
- `compiler/backend/.../IrToGo.kt` (`typeArguments`) and/or `IntrinsicHoles.packageCallArgs` (P-393): pick one rule, state why
- `tests/golden/generic_any_typed_argument/` (new)

## Acceptance criteria
- [x] every form in Q945 builds, `go vet` clean, prints Kotlin's result
- [x] no other golden `.go` changes without a stated reason; no `any(...)` noise where Go already infers correctly
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Q945 row in docs/open-questions.md lists the two fix options: keep Go type arguments in `typeArguments` when a typed argument contradicts the inferred one, or `any(x)` every typed non-interface value in package-call holes. Build failure today, not silently wrong.

## Completion note (2026-12-19)
- Summary: one rule, applied where the compiler can state it: Go must infer the type argument Kotlin instantiated, and Go infers no interface from a typed value of another Go type (an `int64`, a `float32`, a `*Circle`, another interface `Named`, a `func`). `contradictsIface` (IrToGo) decides it for an argument of a parameter `T` instantiated with an interface (`Any`, `Any?`, `Number`, an interface or open class, a Go interface): the Go value is typed (no untyped constant, no `nil`) and the Go type of its Kotlin type (of the operand of an upcast `l as Any`) is not that interface, unless `exprAs` converts it to the interface by a typed call (`convertsToGoAny`, `typeParamToIface`, `nilRefToIface`, `boxToIface`: `rt.AnyOrNil(n)`, `rt.IfaceOrNil[Shape](c)`, `rt.BoxValue[Named](l)`). (1) A call the compiler writes, whose Go signature it owns (user generic function, extension, constructor `NewBag`, lifted generic member `Bag_tag`), keeps its Go type arguments when any such argument contradicts (`typeArguments` -> `contradictsInference`, also each element of a `vararg vs: T` without a spread): `AddTo[any](xs, l)`, `AddTo[any](xs, int64(4))`, `AddTo[any](xs, f)` for `addTo<Any>(xs, f)`, `AddTo[Shape](shapes, c)`, `NewBag[any](xs, l)`, `Bag_tag[any, string](b, l, "s")`, `AddAll[any](xs, l, float32(2.5), 3)`; `rt.Some[any](l)` for a `T?` parameter (`toOpt`). (2) A Go package function of a stdlib template, whose type parameters the compiler does not know (the template text is fixed), gets the value converted to the interface: `packageCallIface` generalises P-393's `typedForAnyArgs` (same `IntrinsicHoles.packageCallArgs` hook): `slices.Insert(xs, 0, any(l))`, `slices.Insert(shapes, 0, Shape(c))`, `rt.GetOrDefault(vs, "b", any(l))`. The `rt` functions whose element parameter is `any` itself (`rt.ListContains` / `ListIndexOf` / `ListLastIndexOf` and their `Nulls` forms, `ANY_PARAMETER_FUNCTIONS` in IntrinsicCodegen, checked against the `rt` sources by IntrinsicPackageCallTest) infer nothing from it and take the value as it is (`l in xs`, `xs.indexOf(l)`, `xs.remove(l)`, `xs.lastIndexOf(l)`), and so do P-393's constants there now. Why two places: a call the compiler writes can carry type arguments, a template's Go call cannot; type arguments there would need each Go function's type parameter list.
- Golden `.go` changes: `any_element_constant_type` (4 lines): `rt.ListContains(ys, any(int64(3)))` -> `rt.ListContains(ys, int64(3))` (also `float32(2.5)`, `ListIndexOf`, `int64(4)`): the parameter is `x any`, the conversion was noise; its `.kt` comment says so (same line). No other golden changed.
- Deviations: beyond the ticket's forms, also covered: a `T?` parameter (`rt.Some[any](l)`), a vararg, an extension receiver, a constructor, a lifted generic member, an interface value of another interface (`Named` into `Shape` / `Any`) and a function value into `Any`, all the same build failure. A `Set<Any>` / `Map<Any, V>` (`rt.HasKey`, `rt.Lookup`) is rejected before (P-18 key rule), so no key form. `docs/dialect.md`: Generics bullet on inference, P-393 row of Casts. The docs site (`../gokotlinDocs`) is outside the work tree of this run: not updated.
- Findings added: Q950 (suspend callee: `typeArguments` evidence reads the Go arguments shifted by the `ctx`; unverified, possibly silently wrong for a constant of a non-default type).
- Verification: `goldenTest -Pcase=generic_any_typed_argument` PASS (expected output checked by hand against Kotlin semantics; before the fix the same Go had 22 build errors, `go build -gcflags=-e`); `any_element_constant_type`, `cast_constant_operand`, `nullable_ref_into_iface_collection`, `nullable_value_class_into_iface` PASS; `-Pcase=` for every golden / debug case whose Go declares a generic function or calls `slices.Insert`, `rt.GetOrDefault`, `rt.HasKey`, `rt.Lookup`, `rt.GetValue`, `rt.LastIndex`, `rt.Send`, `rt.TrySend`, `rt.Some`, `rt.OptNil`, `rt.CopyInto`, `rt.SeqZipWith` (128 cases) PASS, no `.go` changed (two had conversion noise in a first version, fixed by the `exprAs` exemption above); `:compiler:backend:test` green. Full `goldenTest`, e2e and goktmark not run (sentinel gate).
