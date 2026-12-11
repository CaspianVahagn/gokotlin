# P-227 · A local `Any` / `Comparable<*>` is declared at the Go type of its initializer (found in P-217)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-217, Q576) |
| Depends on | P-217 |
| Route | major |
| Spec | `IrToGo.variable` / `needsDeclaredType`, `backingVariable` (`toGoAny`, P-217) |

## Goal
A local `var localAny: Any = count` is `var localAny any = Count`, so `localAny = "t"` and a smart cast `v.(string)` compile, as for a top-level property since P-217.

## Scope
- in: `var localAny: Any = count; localAny = "t"`; `val v: Any = name; if (v is String) v.length`; the same for `Any?` and `Comparable<*>`.
- out: top-level properties (P-217).

## Deliverables
- `compiler/backend` (`needsDeclaredType`: move P-217's `toGoAny` rule in, used by both locals and top-level properties); golden case (output)

## Acceptance criteria
- [x] the forms above compile and print Kotlin's result; locals whose Go types agree keep `x := init`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Build failure today (vet error), not silently wrong. May change the `.go` of local goldens: check each change is a needed declaration, not churn.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `IrToGo.needsDeclaredType` now holds P-217's `toGoAny` rule (`TypeMapper.isGoAny(declared) && map(initType) != map(declared)`), so a local (`variable()`) and a
  top-level property (`backingVariable`, its separate `toGoAny` dropped) of `Any`, `Any?` or `Comparable<*>` whose initializer has another Go type are declared at `any`:
  `var localAny: Any = count; localAny = "t"` is `var localAny any = count`, `val v: Any = name; if (v is String) v.length` is `var v any = name` and `v.(string)`, also
  `var n: Any? = count` (later `null`), `var c: Comparable<*> = name` (later `c = count`), an interface value (`var s any = MakeShape()`), a class-bounded `t: T`, inside a
  lambda. Refinement (new `convertsToGoAny`): an initializer that `exprAs` converts by a call Go already types `any` keeps the short form, so the Go types agree:
  `boxed := rt.AnyOrNil(Maybe(true))` of an `Int?`, `a := rt.Erase(t)` of a `t: T` (P-219), an `rt.Opt`, a nullable pointer (`rt.IfaceOrNil[any]`); `same := v` of a
  `v: Any` as before. Golden `local_any_declared_type` (output checked by hand against Kotlin).
  Existing goldens whose `.go` changed, each an explicit local `: Any` / `: Any?` whose initializer Go typed otherwise (the variable now has the Go type of its Kotlin
  type; no output changed): `companion_supertype` (`var any_ any = PCompanion`), `equality` (`var nan any = zero / zero`, `negZero`, `posZero`), `iterable_print_templates`
  (`var asAny any = None()`), `numeric_edges` (`var boxedFloat any = float32(1.5)`), `pair_equals_widened` (`var q any = AnyOf(p)`, `var tr any = &rt.Triple...`), `pairs`
  (`var any_ any = &rt.Pair...`), `pairs_variance` (`h`, `tri`), `print_mutable_collections` (`var any_ any = zs`), `stdlib_iterable_widening` (`var seen any = F(sqs)`),
  `user_iterable_widening` (`var seen any = shapes`), `unsigned_more` (`var any_ any = uint(5)`). One top-level property back to the short form by the refinement, its Go
  types agree: `top_level_iface_var` `var AnyBox = rt.AnyOrNil(MaybeN)` (was `var AnyBox any = ...`).
- Deviations from ticket/spec (+ ADR link): none. The `convertsToGoAny` refinement is beyond the moved rule: without it `a := rt.Erase(t)` (`type_param_value_to_any`) and
  `c := rt.AnyOrNil(n)` (`box_into_comparable_star`) became `var ... any = ...`, churn where the Go types agree.
- Findings / open questions added to docs/open-questions.md: none. Q576 closed (moved to docs/close_questions.md).
- Verification (targeted only, owner rule): `./gradlew goldenTest -Pcase=local_any_declared_type` PASS; one by one (with `-PupdateGolden`, then the diff reviewed) every golden
  with a local `: Any` / `: Any?` / `: Comparable<` (29 cases incl. `casts_any_local`, `top_level_iface_var`, `type_param_value_to_any`, `box_into_comparable_star`,
  `smart_casts_p13`, `star_projection`, `type_test_of_comparable_star`), the goldens with an inline function of an `Any` parameter (`collection_fusion_inline`,
  `is_type_unrelated`, `reified_cast_primitive_operand`, `reified_casts`) and those calling `error(...)` / `assertNull(...)` (`exception_member_names`, `preconditions`,
  `test_assertions`, `test_basic`, `test_failure`, `todo_nothing`): 39 PASS. `./gradlew e2eTest -Pcase=go_value_structs` and `-Pcase=bubbletea_showcase` (locals `: Any` /
  `: Any?`) PASS. `./gradlew :compiler:backend:test` PASS. Launcher: no local of `Any` / `Comparable<*>` in `launcher/` sources and no `error(...)` / `assertNull`
  call, `launcherSync` not run. Docs: `docs/dialect.md` (Casts: new bullet; Top-level properties: P-217 paragraph), `../gokotlinDocs` `guide/basics.mdx`,
  `reference/agents.mdx` edited; `pnpm run publish` not run (brief).
