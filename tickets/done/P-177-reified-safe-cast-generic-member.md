# P-177 · `as? T` in an inline reified member of a generic class emits broken Go (GK-048)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | P-156, P-157 |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-048"; P-156, P-157 completion notes |

## Goal
`val t = m as? T; if (t != null) f(s, t)` and `(m as? T)?.let { f(s, it) }` inside an inline reified member of a generic class compile to valid Go.

## Scope
- in: the Go copy of the member (P-156 `SpecializeGenericReceivers`) plus P-157 reified casts: the safe-cast temporary keeps the substituted type instead of the type parameter `T` (`_t1.Value undefined (type T has no field or method Value)`)
- in: also `as? T` on the `?.let` path and the `as T` form, all in a member of a generic class; check top-level inline reified functions stay as they are

## Acceptance criteria
- [x] golden `inline_member_generic_reified_safe_cast` covering `as? T` + null check, `(m as? T)?.let {}`, `m as T`, `m is T` in a member of `class B<S>`; it builds and runs
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-048 (genki `GOKOTLIN-0.5.0-alpha.md` L9, section 7 draft). Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: the root cause was not the specialized copy of P-156 (the calls inline with `T` and `S` substituted and were already right) but the Go copy of the member itself (`B_on[S, T any]`, emitted for every member): there `T` is a Go type parameter and the `T?` of `m as? T` is an `rt.Opt[T]` (Q112, ADR-0021), while `IrToGo.typeOperator` emitted `rt.AsOrNil[T](m)`, a `T`, which the later `.Value()` of the null check / `?.let` could not read. Now a safe cast whose result `T?` is an `rt.Opt[T]` is `rt.AsOpt[T](x)`, and `x as T?` of such a `T` is `rt.AsOptCast[T](x, "T")` (new in `rt/opt.go`, table tests in `rt/opt_test.go`; `AsOpt` is null, not the zero value, for a failed cast to `Int`). A `T?` used inside another type (`(S, T?) -> String`) keeps the Go type `T` and `rt.AsOrNil`. The fix also covers unchecked `as? S` in non-inline generic members and functions, which hit the same Go error. Golden `inline_member_generic_reified_safe_cast`: `as? T` + `!= null` / `== null`, `?.let`, `?: return@add`, `is T`, nested lambda, two reified parameters, `T?` in a function type, `as? T` / `as T?` / `as T` results (incl. `ClassCastException`), an inline lambda parameter, a class with two type parameters (`Router<K, V>`), `T = Int` (a failed cast is null, `0` is `0`), a top-level reified function, an unchecked `as? S`, a cast of an `rt.Opt[T]` operand. Docs: `docs/dialect.md` Casts (table row and bullet).
- Deviations from ticket/spec (+ ADR link): none. The ticket's guess (the temporary keeps `T` after specialization) did not hold; the copy keeps `T` by design.
- Findings / open questions added to docs/open-questions.md: Q517 (a reified cast whose inlined operand is a primitive / `String` / `null` literal is still unsupported, top-level too; P-157 follow-up), Q518 (unchecked `as? S` is a checked cast in Go).
- Verification: `./gradlew goldenTest -Pcase=inline_member_generic_reified_safe_cast` (before the fix: vet `t.Value undefined (type T has no field or method Value)`), `-Pcase=inline_member_generic_class`, `-Pcase=reified_casts` PASS; `(cd rt && go vet ./... && go test ./...)` PASS; `./gradlew build` (397 goldens + 9 debug cases, launcherCheck) PASS; `./gradlew e2eTest` 23/23 PASS.
