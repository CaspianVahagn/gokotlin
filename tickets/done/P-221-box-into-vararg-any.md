# P-221 · A box given to a `vararg` `Any?` element or a Go `...any` keeps the box (found in P-219)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-219, Q568) |
| Depends on | P-219 |
| Route | major |
| Spec | `IrToGo.callArgs` (vararg parts without a spread), `GoCalls.arguments` (Go variadic); docs/dialect.md (casts: "`Int?` given to `Any` / `Any?` is the value or nil", Q103, P-203) |

## Goal
A nullable value type (`Int?`, a `*int` box) given as an element of a `vararg xs: Any?` or of a Go `...any` parameter is its value or nil, as everywhere else an `Int?` goes into an `any`.

## Scope
- in: `fun vaN(vararg xs: Any?) = xs.joinToString(" ") { takeAnyN(it) }` with `val n: Int? = 3; vaN(n, 1)` prints `other int` (Kotlin `int int`: the element is the box
  `*int`, `IrToGo.callArgs` passes vararg elements without a spread as `expr(part.expr)`, no `exprAs`); `fmt.Sprint(n)` (`import go.fmt.sprint`) prints the address of the box
  (`GoCalls.arguments`, Go variadic elements are `host.expr(e)`). A nullable class reference given there (`(*Circle)(nil)` where Kotlin has null) probably has the same hole
  (`rt.IfaceOrNil`). Verified 2026-12-11 (scratch golden, P-219).
- out: a value of a type parameter there (P-219: `rt.Erase` already); a spread (`*arr`, its elements are of the array's type).

## Deliverables
- `compiler/backend` (`callArgs`, `GoCalls.arguments`: `exprAs` of each element at the vararg element type, as the spread / `sliceOf` path does); golden case (output)

## Acceptance criteria
- [x] `vaN(n, 1)` prints `int int`, `vaN(none, 1)` of `val none: Int? = null` `null int`, `sprint(n)` prints `3`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Using `exprAs` for every vararg element may change the `.go` of many goldens (an `Int` given to a `vararg xs: Int?` already compiles: check what it is today first).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../IrToGo.kt` `callArgs`: each element of a `vararg` without a spread goes through `argAs` at the declared element type (as a single
  parameter does: `exprAs` at the instantiated type, `rt.Opt` for a `T?` of a generic callee of the program), instead of `expr` (P-219 had made only a type-parameter
  value into an `any` element go through `exprAs`). `codegen/GoCalls.kt` `arguments`: each element of a Go variadic without a spread is `host.exprAs(e, elem)` at the
  instantiated element type, then the stub token conversion as before (P-219: only a type parameter). So a box (`Int?`) given to `vararg xs: Any?` or to a Go `...any`
  is `rt.AnyOrNil(n)`, a nullable class reference `rt.IfaceOrNil[any](c)` (and `rt.IfaceOrNil[Shape](c)` for `vararg xs: Shape?`, a typed nil before), an `Int` given to
  `vararg xs: Int?` `rt.Ptr(1)` (Go that `go vet` rejected before), a `Long` constant given to a Go `...any` `int64(3)` (`%T` printed `int` before). The spread paths
  are unchanged (a spread mixed with elements already converted its elements in `sliceOf`).
- Golden changes: new `vararg_any_box` (the ticket's `vaN(n, 1)`, `vaN(none, 1)`, `sprint(n)`; a nullable class, a `null` literal and a `Long` box into `vararg Any?`;
  a vararg after a regular parameter passed on by spread; `Int` / box / null into `vararg Int?`; nullable class into `vararg Shape?`; a generic `vararg xs: T` at
  `T = Int?` and `T = Any?`; a spread mixed with elements; a spread alone; evaluation order and count of side-effecting elements; Go `...any` with `Sprint` / `Sprintf`
  incl. `%T` of a `Long` constant and box; a non-null `Any` vararg; expected output written by hand from Kotlin's semantics, passed on the first run). No existing
  golden `.go` changed (see Verification).
- Deviations from ticket/spec (+ ADR link): none. Beyond the named forms (same hole, same rule): a nullable class into `vararg xs: Shape?` (typed nil in the
  interface), an `Int` into `vararg xs: Int?` (did not compile), a `Long` / `Float` constant into a Go `...any` (kept Go's default type).
- Findings / open questions added to docs/open-questions.md: Q568 resolved (moved to close_questions.md); Q570 (a spread of an array whose Go element type differs from
  the variadic's, `*arrayOf<Int?>(n)` into `vararg xs: Any?`, is Go that `go vet` rejects; new ticket P-224, after the release).
- Verification (targeted only, owner rule): `./gradlew goldenTest -Pcase=vararg_any_box`: PASS (`gofmt -l`, `go vet` clean). Every golden whose Kotlin sources
  mention `vararg`, `import go.` or `ptr(` (94 cases: all Go variadic calls and all Kotlin vararg functions of the goldens; stdlib vararg functions are
  `@GoIntrinsic`s and do not go through `callArgs`), one by one with `-Pcase=`: all PASS with no `.go` change (incl. `type_param_value_to_any`, `args`,
  `vararg_spread_copy`, `go_nullable_vararg`, `go_iface_packages`, `ptr_deref`, `docs_interop_examples`). `./gradlew launcherSync`: `gokt/` unchanged. e2e / interop
  sources pass only `String` / `Int` / `Cmd` elements to variadics (not run). No backend unit test covers `callArgs` / `GoCalls`. Docs: `docs/dialect.md` (S1-06
  vararg, casts), `../gokotlinDocs` `guide/functions-and-lambdas.mdx`, `guide/null-safety.mdx`, `guide/generics.mdx`, `reference/agents.mdx` (site not published).
