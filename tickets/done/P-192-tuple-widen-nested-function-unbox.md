# P-192 · Tuple widening of a nested tuple, a function component or a box to `Any?` (found in P-190)

| Field | Value |
|---|---|
| Stage / WP | compiler (tuples, S3-27 follow-up), found in P-190 |
| Depends on | P-190 |
| Route | major |
| Spec | S3-27 (tuple widening), ADR-0019 (nullable values), ADR-0021 (variance), `IrToGo.tupleWiden`, `rt.Widen` (rt/tuples.go) |

## Goal
`rt.WidenPair` / `rt.WidenTriple` convert every component the way Kotlin's covariance allows, not only by a Go type assertion (plus the box of P-190).

## Scope
- in: a component that is a tuple of other type arguments (`Pair<Pair<Int, String>, Int>` as `Pair<Pair<Int?, String>, Int>`, or `Pair<Sq, String>` as `Pair<Shape, String>` inside): today `ClassCastException: interface conversion: interface {} is *rt.Pair[*main.Sq,string], not *rt.Pair[main.Shape,string]`
- in: a component of a function type of other Go types (`Pair<() -> Sq, Int>` as `Pair<() -> Shape, Int>`): today `interface {} is func() *main.Sq, not func() main.Shape`
- in: a boxed component widened to `Any?` / an interface (`Pair<Int?, String>` as `Pair<Any?, Any>`): today **silently wrong**, the `*int` box is stored in the `any`, so `p.first is Int` is `false` and `p.first as Int` throws (`rt.AnyOrNil` is what a single value gets). `rt.Widen` cannot tell a box from a class pointer: the backend knows the types
- in (optional): a literal `Pair(a, b)` / `a to b` widened to other type arguments is made as the literal of the target type (`&rt.Pair[*int, *string]{First: rt.Ptr(3), ...}`), no copy and no reflection at run time
- out: lists inside a tuple (Q471, already a diagnostic)

## Deliverables
- the conversion per component in `compiler/backend` (`IrToGo.tupleWiden`), or a diagnostic for what stays unsupported; rt helpers + table tests if needed
- golden case `pair_widen_nested_components`

## Acceptance criteria
- [x] these print `4`, `9` and `true 6` (or the first two are a diagnostic with a `.kt:line:col`, never a panic):
  ```kotlin
  interface Shape { fun area(): Int }
  class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
  fun nestedClass(p: Pair<Pair<Sq, String>, Int>): Pair<Pair<Shape, String>, Int> = p
  fun fn(p: Pair<() -> Sq, Int>): Pair<() -> Shape, Int> = p
  fun anyOf(p: Pair<Int?, String>): Pair<Any?, Any> = p
  fun main() {
      println(nestedClass(Pair(Pair(Sq(2), "a"), 2)).first.first.area())
      println(fn(Pair({ Sq(3) }, 1)).first().area())
      val a = anyOf(Pair(5, "five"))
      println("${a.first is Int} ${a.first as Int + 1}")
  }
  ```
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Found while fixing P-190 (`rt.Widen` boxes `T` to `*T` by reflection when the assertion fails). The same check for lists: `listWiden` rejects a list of boxes with a diagnostic (`a list of kotlin.Int? as ...`), so lists do not have the box flaw.
`rt.WidenList` converts each element with the same `rt.Widen`: a list of functions of other Go types (`List<() -> Sq>` as `List<() -> Shape>`) probably has the function flaw too (not verified in P-190); check it here.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `IrToGo.tupleWiden` converts per component where `rt.Widen` (a type assertion, or the box of P-190) is not enough (`ownConversion`): a nested tuple of other Go type arguments is widened itself, a function of another Go func type gets the adapter of function types (`funcWiden` split into `funcAdapter` over a Go value; a component is read once, as the argument of the closure), a box that goes into an interface is its value (`rt.AnyOrNil`, `rt.Widen[I](rt.AnyOrNil(x))` for an interface other than `Any`), a nullable class into an interface `rt.IfaceOrNil`, a value into its box `rt.Ptr`, a type parameter keeps `rt.Widen`. Such a tuple is built as `&rt.Pair[A2, B2]{First: ..., Second: ...}` from a non-null variable, or in a closure called with any other value (evaluated once, nil stays nil: `tupleConv`); a tuple whose components all pass `rt.Widen` stays `rt.WidenPair[A2, B2](x)`. The optional literal form is in: a Kotlin `Pair(a, b)` / `a to b` / `Triple(...)` widened to other type arguments is the literal of the target type, each argument converted by `exprAs` (`tupleLiteral`; the `to` must be `kotlin.to`). `convertGo` (the adapters of function types) widens a tuple result / parameter the same way. The Q471 check (a list inside a tuple) now looks into nested tuples too. The ticket's note checked: a list of functions of another Go type (`List<() -> Sq>` as `List<() -> Shape>`) panicked in `rt.WidenList`; `listWiden` now reports it like a list of boxes or tuples (`copy it with map { }`; `fs.map { f -> fun(): Shape = f() }` works, verified). No rt change. Launcher: `BuildFiles.goWorkGo` is the natural counting loop ending in `return` (P-191), `MoveRoot` builds `Pair(MovePlan(...), null)` / `Pair(null, problem)` without explicit type arguments (P-190 / P-192); `gokt/` regenerated (`MoveRoot.go` byte-identical except one `//line` column).
- Golden changes: new `pair_widen_nested_components` (the acceptance program plus a null box, a nested box, nullable tuple, nullable function component, a Triple of three kinds, a tuple from a call evaluated once, a function returning a tuple, a nullable class / `Long?` into `Shape?` / `Any?`, a type parameter, value-to-box next to box-to-Any, a `var` reassigned after its function component was widened, literal and `to` forms; output checked by hand before `-PupdateGolden`), new diagnostic `list_function_widen_unsupported` (hand-written `.err`). `pairs_variance.go`: `rt.WidenTriple[any, any, Animal](&rt.Triple[int, string, *Dog]{...})` is now `&rt.Triple[any, any, Animal]{First: 1, Second: "two", Third: NewDog()}` (literal form, no copy). `pair_widen_nullable_component.go`: the six literal returns / arguments are literals of the target type (`&rt.Pair[*int, *string]{First: rt.Ptr(3), Second: rt.Ptr("x")}`), no copy and no reflection at run time; `rt.WidenPair` of a variable / call result (`FromVar`, `Maybe(...)`) unchanged. Outputs unchanged; `pair_list_widen_unsupported` unchanged.
- Deviations from ticket/spec (+ ADR link): none. The list-of-functions check is a diagnostic, not a conversion (consistent with lists of boxes and tuples).
- Findings / open questions added to docs/open-questions.md: Q541 (`==` of a tuple and its widened copy is `false`, pre-existing, ticket P-195), Q542 (a `Map` component of a tuple panics in `rt.Widen`, ticket P-194), Q543 (a list of boxes inside a function type is widened by `rt.WidenList` and keeps the boxes, ticket P-194).
- Verification: `./gradlew goldenTest -Pcase=` `pair_widen_nested_components`, `list_function_widen_unsupported`, `pairs_variance`, `pair_widen_nullable_component`, `pair_list_widen_unsupported`, `star_projection`, `pairs`, `pair_transforms`, `destructuring`, `go_tuples`, `go_result_tuple`, `function_type_widening`, `go_func_field_reads`, `go_func_values`, `codegen_papercuts`, `generics_list_widening`, `lambdas`, `lambdas_refs`, `widen_nullable_primitive_list`, `channel_variance_unsupported`, `destructuring_unresolved_extension`, `trailing_lambda`: all PASS; `./gradlew :compiler:backend:test` green; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean / ok; `./gradlew :cli:installDist launcherSync` ok; launcher `gokt-jvm test` ok. Docs: `docs/dialect.md` (Pair/Triple variance bullet, list widening), docs site `guide/data-classes.mdx` (Pair and Triple: widening, example verified by compiling and running it), `guide/generics.mdx` (lists), `pnpm run publish`. Full gate not run (owner rule: targeted verification only).
