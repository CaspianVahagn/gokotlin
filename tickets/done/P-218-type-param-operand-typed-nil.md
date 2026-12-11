# P-218 · A type test of a type-parameter operand sees a typed nil pointer and a box as their Go types (found in P-216)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-216, Q565) |
| Depends on | — |
| Route | major |
| Spec | `IrToGo.anyOf`, `switchOperand`, `typeOperator`; docs/dialect.md (type tests, generics) |

## Goal
`t is Circle` / `when (t) { is Circle -> }` of a `t: T` gives Kotlin's answer when `T` is instantiated with a nullable class or a nullable primitive.

## Scope
- in: the operand of a type test, a cast and a type switch whose Kotlin type is a type parameter is `any(t)`. With `T = Circle?` and `t = null` that is a typed nil
  `(*Circle)(nil)` in an `any`, which `case *Circle:` / `any(t).(*Circle)` match: `fun <T> g(t: T) = when (t) { is Circle -> "circle"; is Sq? -> "sq or null"; else -> "other" }`
  prints `circle` for `g<Circle?>(null)` (Kotlin `sq or null`), `fun <T> c(t: T) = if (t is Circle) "circle" else "other"` prints `circle` for `c<Circle?>(null)` (Kotlin
  `other`). With `T = Int?` the value is a `*int` box: `fun <T> b(t: T) = when (t) { is Int -> "int"; else -> "other" }` prints `other` for `b<Int?>(3)` (Kotlin `int`). All
  verified 2026-12-11 (scratch golden). `rt.Erase(t)` (nil for any nil, the value of a box) is a candidate operand.
- out: subjects that are no type parameter (P-211, P-216)

## Deliverables
- `compiler/backend` (`anyOf` or its callers in `typeOperator` / `typeSwitchStmt`); golden case (output)

## Acceptance criteria
- [x] the three forms above print Kotlin's result for null, a value of the tested class, a box and another value
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Changing the operand of every type-parameter type test touches many goldens (`generics_sealed`, `reified_casts`, ...); check the cost of `rt.Erase` (reflection) against
a plain `any(t)` where `T` cannot be a pointer or box.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../IrToGo.kt`: `anyOf` (the operand of every type test, cast, smart cast, `guarded` if-chain narrowing and type switch of a type-parameter
  value) is `rt.Erase(t)` instead of `any(t)` when `T` may be nullable or a box (`erasesOperand`): nil for any nil (the typed nil `(*Circle)(nil)` of a `T = Circle?`),
  the value of a box (`*int` of a `T = Int?`, also of a `T : Any` instantiated by a `U & Any` of a `U = Int?`), the value of an `rt.Opt` (a `U?` given as a `T`).
  A `T` with an upper bound that is a non-null class of the program (directly or through the bound of a bound; not a value class) keeps `any(t)`: its values are never
  nil and never a box; a `T?` that stays the Go type `T` (a declaration that also uses `List<T?>`, `legacyNullable`) is erased whatever the bound. A target that is a type parameter (the unchecked `t as R`, a type switch case `is R`) keeps `any(t)`, so a box or a typed nil passes as its own Go
  type argument. `typeSwitchStmt` builds the subject after reading the branches (to know whether a case is a type parameter). `t as Any` of such a `T` is
  `rt.As[any](rt.Erase(t), "kotlin.Any")` (the NullPointerException for null; was `t` itself), its implicit cast `rt.Erase(t)`. `rt/null.go` `Erase`: an Opt is its
  value or nil (was the Opt struct; `isNilValue` already saw through it), table test in `rt/null_test.go`.
- Golden changes: new `type_param_operand_erase` (the three forms with null, the tested class, a box, another value; smart-cast reads in branches; statement position,
  `when (val x = t)`, an object branch, `null ->`; `!is`, `is Any`, `is Circle?`, `is Int && t > 2`; `as` / `as?` / `as Int?` / `as Any` / `as Any?` of null, a box, a class,
  another value incl. the NullPointerException and ClassCastException; `T : Any` via `U & Any`; a smart cast to `T & Any` then a switch; a type-parameter bound; an
  interface bound; a class bound (stays `any(t)`); a `T?` of a class-bounded `T` next to `List<T?>` (`T = Circle`, null is `(*Circle)(nil)`); an unchecked `t as R` (stays `any(t)`); a generic class property; an `rt.Opt` given as a `T`; expected output written by
  hand from Kotlin's semantics). `.go` only, same output: `generics_more` (`rt.Erase(x).(int)`), `nullable_smart_cast_final_class` (`rt.IsOrNil[*Sq](rt.Erase(x))`,
  `rt.Erase(_t1).(*Sq)`), `type_switch_nullable_branch` (`switch rt.Erase(t).(type)`, `rt.Erase(_t2).(*Sq)`).
- Cost: `rt.Erase` is reflection; measured (go test -bench, scratch, Go 1.26 amd64): `any(t).(*Circle)` 0.23 ns, `rt.Erase(t).(*Circle)` 9.4 ns, `rt.Erase(t).(int)` 37 ns
  for an `int`, 55 ns for a box (one allocation). Only type tests of a `T` that is not class-bounded pay it.
- Deviations from ticket/spec (+ ADR link): none. Beyond the named forms: `t as Any` (same silently wrong typed nil / box), an `rt.Opt` given as a `T` (the same test saw
  the Opt struct; fixed in `rt.Erase`).
- Findings / open questions added to docs/open-questions.md: Q565 resolved; Q567 (a `T` value given to `Any` / `Any?` keeps the box / typed nil: `takeAny(t)` of
  `T = Int?` is not `is Int`, silently wrong, new ticket P-219).
- Verification (targeted only, owner rule): `./gradlew goldenTest -Pcase=type_param_operand_erase`: PASS; changed `.go` (updated with `-PupdateGolden -Pcase=`, then PASS):
  `generics_more`, `nullable_smart_cast_final_class`, `type_switch_nullable_branch`; neighbours one by one, all PASS, no `.go` changed: `template_var_switch_edges`,
  `generic_nullable_t`, `generics`, `generics_sealed`, `inline_reified`, `reified_casts`, `casts`, `casts_any_local`, `smart_casts_p13`, `generics_open`,
  `collection_fusion_inline`, `export_types`, `generic_class_key_comparable`, `generics_list_widening`, `hashed_generic_unsupported`, `inline_member_generic_class`,
  `inline_member_generic_reified_safe_cast`, `is_type_unrelated`, `iterable_values`, `list_contains_equality`, `list_copy_slices_clone`, `mutable_list_iterable_view`,
  `pair_widen_nested_components`, `reified_cast_primitive_operand`, `sequences_types`, `star_projection`, `star_projection_unsupported`, `stdlib_iterable_widening`,
  `suspend_basic`, `try_catch_more`, `user_iterable_interfaces`, `user_iterable_widening`, `user_iterable_widen_unsupported`, `user_iterator_widening`,
  `user_iterator_widen_unsupported` (every golden with a generic declaration and a type test or cast, plus every `.go` with `rt.Erase` / `.Any()`, re-run after the rt
  change); `./gradlew :compiler:backend:test --rerun` PASS; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` PASS. Launcher: neither `launcher/src` nor its
  generated Go (`gokt/`, `launcher/gen`) has a type test or cast of a type-parameter value, so its Go is unchanged (launcherSync not run); e2e sources have none either.
  Full gate, e2e and docs site not run / not edited (brief: the docs-site edits are in the report).
