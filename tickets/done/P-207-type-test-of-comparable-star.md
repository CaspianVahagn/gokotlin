# P-207 · `is` / `as` / `as?` on a `Comparable<*>` operand (the value type of a mixed literal) is reported, though Go's type is `any` (found in P-203)

| Field | Value |
|---|---|
| Stage / WP | compiler (type tests, S3-08 follow-up), found in P-203 |
| Depends on | P-203 |
| Route | major |
| Spec | `IrToGo` type operators (`typeOperatorProblem`, `valueOperandOperator`), `TypeMapper.anyType` (`Comparable<*>` is `any`), `TypeMapper.isGoAny` |

## Goal
A type test or cast of a value whose Kotlin type is `Comparable<*>` (Go `any`) works as it does on an `Any`.

## Scope
- in: `val mixed = mapOf("n" to 1, "s" to "x"); println(mixed["n"] is Int)`, `mixed["n"] as Int`, `mixed["s"] as? String`, `when (mixed["n"]) { is Int -> ... }`: each is today `unsupported: instanceof from kotlin.Comparable? to kotlin.Int (the operand must be Any or an interface / open class of the user's code ...)`. Since P-203 a box stored there is its value, so the Go type assertion on the `any` gives Kotlin's answer. Workaround today: `val v: Any? = mixed["n"]` first.
- in: other operand types whose Go type is `any` (`TypeMapper.isGoAny`: an erased `Box<in X>` keeps its own diagnostic).
- out: casts *to* `Comparable` (a primitive is an instance of `Comparable<Int>`: stays reported, P-184).

## Deliverables
- `compiler/backend` (the operand check of type operators); golden case

## Acceptance criteria
- [ ] the four forms above print Kotlin's result (`true`, `1`, `x`, the `Int` branch); a null value is `false` / NullPointerException / `null` as in Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found while writing golden `box_into_comparable_star` (P-203), which goes through `Any?` for this reason.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../IrToGo.kt`. `operatorTarget` accepts every operand whose Go type is `any` (`TypeMapper.isGoAny`: `Comparable<*>`, the value type of a mixed
  literal, besides `Any`), so `is` / `!is` / `as` / `as?` / `as T?` / the smart cast and the comma-ok narrowing / type switch of a `when` are those of an `Any`'s
  (`rt.Is[int](mixed["n"])`, `rt.As[int](...)`, `rt.AsPtrOrNil[string](...)`, `switch _t1.(type)`). Since P-203 a box stored in such an `any` is its value, so the Go
  assertion gives Kotlin's answer; null is `false`, `NullPointerException` (`rt.As` of nil), `null`. The comparison on a smart-cast operand (`v is Int && v > 0`, Q102)
  uses the same predicate (was `operator greater on kotlin.Comparable?, kotlin.Int`). A cast *to* `Comparable` stays reported (P-184).
- Golden changes: new `type_test_of_comparable_star` (the four forms of the ticket, `when (val c = ...)` with a smart cast, a missing key: `is` false / `!is` true / `as?` null /
  `as Int?` null / `as Int` NullPointerException, a `ClassCastException`, `!is`, `is Int?`, a box stored by P-203, a `Comparable<*>?` parameter in a `when` with smart casts,
  local narrowing and `&&` comparison, a non-null `Comparable<*>` local, a class of the program as the target, elements of a mixed list in `filter` / `map` / `for`; output
  checked against Kotlin's semantics by hand). Existing goldens unchanged.
- Deviations from ticket/spec (+ ADR link): none. Beyond the four forms: the comparison of a smart-cast operand (`&&`), which failed in the same way.
- Findings / open questions added to docs/open-questions.md: Q554 resolved. Not touched: `"$v"` of a `Comparable<*>` value is still `value of type kotlin.Comparable in a
  string template` (no type test involved; reported in the P-207/P-208 report).
- Verification (targeted only, owner rule): see P-208 (one run for both).
