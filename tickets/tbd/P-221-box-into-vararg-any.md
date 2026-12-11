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
- [ ] `vaN(n, 1)` prints `int int`, `vaN(none, 1)` of `val none: Int? = null` `null int`, `sprint(n)` prints `3`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Using `exprAs` for every vararg element may change the `.go` of many goldens (an `Int` given to a `vararg xs: Int?` already compiles: check what it is today first).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
