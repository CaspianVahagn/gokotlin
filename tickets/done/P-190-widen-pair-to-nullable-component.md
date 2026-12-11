# P-190 · `Pair(null, "text")` returned as `Pair<T?, String?>` panics at run time (`rt.WidenPair`, string to *string)

| Field | Value |
|---|---|
| Stage / WP | compiler (tuples, S3-27 follow-up), found in P-174 |
| Depends on | — |
| Route | major |
| Spec | S3-27 (tuple widening), ADR-0019 (nullable values) |

## Goal
A `Pair` / `Triple` whose component is widened from a non-null type to its nullable form (`String` to `String?`, `Int` to `Int?`) converts the value, instead of a type assertion that panics.

## Scope
- in: `rt.WidenPair` / `rt.WidenTriple` (`rt/tuples.go`) or the call site in the backend that picks them: a component whose Go type changes from `T` to `*T` (a boxed nullable) needs `rt.Ptr`, not `v.(T2)`
- out: other covariant generic types (lists of boxes); file them when found

## Deliverables
- the fix in `compiler/backend` and/or `rt/tuples.go` (+ table test)
- golden case `pair_widen_nullable_component`

## Acceptance criteria
- [x] this program prints `true refused` (today: `ClassCastException: interface conversion: interface {} is string, not *string` at the `return Pair(null, ...)`, generated `rt.WidenPair[*Plan, *string](&rt.Pair[*Plan, string]{...})`):
  ```kotlin
  class Plan(val n: Int)
  fun plan(fail: Boolean): Pair<Plan?, String?> {
      if (fail) return Pair(null, "refused")
      return Pair(Plan(1), null)
  }
  fun main() { val (p, problem) = plan(true); println("${p == null} $problem") }
  ```
- [x] the same for `Triple`, and for `Int` to `Int?`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Found while porting `MoveRoot.plan` to the launcher (P-174): the launcher avoids it with explicit type arguments (`Pair<MovePlan?, String?>(null, problem)`, `refused` in `launcher/src/main/kotlin/MoveRoot.kt`). A silently wrong Go program (a panic at run time) for valid Kotlin: higher priority than a diagnostic gap.

## Completion note
- Date: 2026-12-11
- Summary: `rt.Widen` (rt/tuples.go), which `rt.WidenPair` / `rt.WidenTriple` (and `rt.WidenList`) use per component, boxes a value whose target type is the pointer to its own type (`string` as `*string`, `int` as `*int`, ADR-0019) by reflection when the type assertion fails; a class (already a pointer) still passes the assertion and stays the same pointer; nil stays nil; any other mismatch still panics as before. The generated Go is unchanged (`rt.WidenPair[*Plan, *string](&rt.Pair[*Plan, string]{...})`). Table test `TestWidenToBox` (Pair / Triple, `Int`, `String`, class identity, zero values, an existing box, no aliasing, the panic kept).
- Deviations from ticket/spec (+ ADR link): fixed in rt, not in the backend (the ticket allows either); a literal is still copied (one `reflect.New` per boxed component), the literal-of-the-target-type form is an optional item of P-192.
- Findings / open questions added to docs/open-questions.md: none; new ticket P-192 (same helper, other components: a nested tuple and a function component panic, a box widened to `Any?` keeps the box, silently wrong). Lists: `listWiden` already rejects a list of boxes with a diagnostic; `WidenList` of function elements noted in P-192 (unverified).
- Verification: `./gradlew goldenTest -Pcase=pair_widen_nullable_component` (new: the ticket program prints `true refused`, `Int`/`String`/`Double`/`Boolean`/`Char` boxes, Triple with a class identity, `to`, a variable, a nullable tuple) PASS; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean / ok; existing `pairs`, `pairs_variance`, `pair_transforms`, `pair_list_widen_unsupported`, `go_tuples`, `go_result_tuple`, `destructuring` PASS. `docs/dialect.md` (Pair / Triple variance) updated; the docs site has no tuple-variance passage.
