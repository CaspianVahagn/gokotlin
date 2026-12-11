# P-228 · A `T` holding the box of a non-scalar value class keeps the box in an interface (found in P-226)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-226, Q579) |
| Depends on | P-226 |
| Route | major |
| Spec | `rt.Widen` (`isScalarKind`, P-222), `rt.BoxValue` (P-226), `IrToGo.spreadSlice` (P-224 diagnostic for non-scalar boxes) |

## Goal
`fun <T : Named?> gen(t: T) = takeNamed(t)` with `T = Ids?` (`value class Ids(val xs: List<Int>) : Named`) gives `takeNamed` the value `Ids`, so `n is Ids` is `true` as in Kotlin.

## Scope
- in: `rt.Widen` into an interface unwraps the box of any named value class whose value type implements the target, not only scalar kinds; the same for `rt.WidenList` (and so the P-224 spread diagnostic for non-scalar boxes can go).
- out: a value class over a class reference (Q578, vet error).

## Acceptance criteria
- [x] `gen<Ids?>(Ids(listOf(1)))` makes `n is Ids` true, `gen<Ids?>(null)` gives null; a spread of `Array<Ids?>` into `vararg Named?` compiles and is right
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Silently wrong, pre-existing. Keep the cost of `rt.Widen` on class pointers (P-222 benchmark) unchanged.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `rt.Widen` into an interface (`Named?`, `Any`) now unwraps the box of a value class whose value is no Go scalar as well: a pointer whose element is a
  named slice, map, function or channel type with methods on its value (the generated `String` / `HashCode` / `Equals` of a value class;
  `rt.isCollectionValueClass` in `rt/equals.go`), if that value implements the target. `rt.WidenList` follows (it widens each element with `rt.Widen`). The
  same test is in `rt.Erase` (and so in `Opt.optAny`), the `Any?` of a `T` (P-219) and the operand of `is` / `as` / `when` of a `T` (P-218), which had the
  same scalar-only limit: `genAny<Ids?>(i)` into `Any?` and `t is Ids` were `false` as well. A class pointer (a pointer to a struct) is never unwrapped and
  pays only the kind test as before (`k != reflect.Struct` first). The P-224 spread diagnostic for non-scalar boxes (`IrToGo.spreadSlice`, `scalarBox`) is
  removed: an `Array<Ids?>` spread into `vararg Named?` / `vararg Any?` is `rt.WidenList[Named](arr)...`. Golden `type_param_nonscalar_box_into_iface`
  (list / map / set value classes: argument, local, result, collection element, way back to `T`, `Any?`, `is` / `as` / `when`, `List<T : Any>` widening,
  spreads); golden `vararg_spread_widen_unsupported` keeps only the `Array<List<Int>>` into `vararg Iterable<Int>` case. rt tests
  `TestWidenNonScalarBox`, `TestEraseValueClassBox`, benchmark `BenchmarkWiden` (rt/tuples_test.go, committed; P-222 measured in a scratch file).
- Cost (Go 1.26 amd64, the P-222 `Widen` and the new one side by side in one scratch benchmark run, 9 samples each, median old / new; two runs on a machine
  shared with other builds): class pointer to an interface 22.1 / 22.5 ns and 22.6 / 23.8 ns, class pointer to `Any` 11.5 / 11.3 ns and 13.3 / 14.1 ns, so
  unchanged within the noise; the box of a list value class to its interface 22 ns keeping the box (wrong) / 160 to 190 ns giving the value (one allocation
  of the slice header, like the 130 to 165 ns of a string value class box). `BenchmarkWiden` in rt/tuples_test.go keeps these forms measurable.
- Deviations from ticket/spec (+ ADR link): `rt.Erase` changed too (same root cause, the `Any` target of the ticket title); no ADR needed. A value class over
  a function type or over a struct value (`Map.Entry`, `IndexedValue`) has no form (reported at the class: `toString` / `==` of the property), so the only
  boxes that `rt.Widen` keeps are those of Q578 (a value class over a class or a nullable type), which do not compile.
- Findings / open questions added to docs/open-questions.md: Q579 resolved (moved to close_questions.md); Q585 (a value class over a value class over a
  list is Go that does not compile: `Ids(b) != Ids(_t1)` in its `Equals`).
- Verification: `(cd rt && go vet ./... && go test ./...)` pass; `go test -run XXX -bench BenchmarkWiden` (numbers above); `./gradlew goldenTest -Pcase=<c>` PASS
  for `type_param_nonscalar_box_into_iface`, `vararg_spread_widen_unsupported` and the 35 other cases whose Go uses `rt.Erase` / `rt.Widen` / `rt.Opt` /
  `rt.BoxValue` (incl. `type_param_into_iface`, `type_param_vararg_iface`, `nullable_value_class_into_iface`, `vararg_spread_widen`, `type_param_operand_erase`,
  `type_param_value_to_any`). Full gate left to the sentinel.
