# P-224 · A spread of an array whose Go element type differs from the vararg element type is Go that does not compile (found in P-221)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-221, Q570) |
| Depends on | P-221 |
| Route | major |
| Spec | `IrToGo.callArgs` (spread alone: `f(arr...)`), `GoCalls.arguments` (spread into a Go variadic); docs/dialect.md (S1-06 `vararg`, ADR-0021 widening) |

## Goal
A spread `*arr` of an `Array<Int?>` (a `[]*int`) into a `vararg xs: Any?` (`...any`), or of another array whose Go element type differs from the variadic's, is a converted
slice (or a diagnostic), not Go that `go vet` rejects.

## Scope
- in: `fun vaN(vararg xs: Any?)`, `val arr = arrayOf<Int?>(n)`, `vaN(*arr)` is `VaN(slices.Clone(arr)...)`: `cannot use slices.Clone(arr) (value of type []*int) as []any
  value in argument to VaN`; `fmt.Sprint(*arr)` (`import go.fmt.sprint`) the same. Verified 2026-12-11 (scratch golden, P-221). Probably the same for `*arrayOf(Circle(1))`
  into `vararg xs: Shape` (`[]*Circle` as `...Shape`, unverified).
- out: elements without a spread (P-221: each is converted to the element type); a spread mixed with elements (already `append([]any{...}, arr...)`, which has the same
  hole for the spread part).

## Deliverables
- `compiler/backend` (a spread whose Go slice type differs from the variadic's: an element-wise copy as `listWiden` / `rt.Widen` does, with `rt.AnyOrNil` for a box
  into `any`, or a diagnostic); golden case (output)

## Acceptance criteria
- [x] `vaN(*arr)` of `arrayOf<Int?>(3, null)` prints Kotlin's result (`int null` with a `takeAnyN` body), `sprint(*arr)` prints `3 <nil>`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Not silently wrong (`go vet` fails, the build stops). After the 0.6.0-alpha release (batch freeze).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../IrToGo.kt`: new `spreadSlice` (with `scalarBox`) makes the spread `*arr` of an `Array<A>` given to a vararg of the instantiated
  element type `B` the slice the Go variadic takes. Same Go type: the array as before (Q51 `slices.Clone` rules unchanged). Otherwise a copy, as a list is widened:
  `rt.PtrList(arr)` for a value into a box (`Array<Int>` into `vararg xs: Int?`), `rt.WidenList[B](arr)` into `Any` / `Any?` / a Go `...any` / an interface of the
  program or of Go (`rt.Widen` makes a box its value or nil, P-222; a nil pointer the nil interface; a type parameter as P-222 does; `rt.WidenStructList` for Go
  structs into a named Go empty interface, P-119). The copy is Kotlin's, so no `slices.Clone` is added. `callArgs` uses it for a spread alone; `sliceOf` for the spread
  part of a mix and of `arrayOf(*arr, x)` (a leading converted spread is the new slice itself, no `append([]T(nil), ...)`), and `sliceOf` now converts the elements of a
  call's mix at the instantiated declared element type (same as `argAs` for varargs, whose `T?` is never an Opt). `codegen/GoCalls.kt` `arguments`: a spread into a Go
  variadic without a stub token and not of a defined Go func type goes through the new `ClassHost.spreadAs` (`fmt.Sprint(rt.WidenList[any](arr)...)`). Reported
  instead of converted: the box of a value class whose value is no Go scalar (`rt.Widen` would keep the pointer) and elements that `rt.Widen` cannot make the interface
  (`elementWidenProblem`: an `Array<List<Int>>` into `vararg xs: Iterable<Int>`). Any other differing pair is left as before (no known conversion; Go reports it).
- Deviations from ticket/spec: the spread part of a mix (`vaN(1, *arr)`) was "out" in the ticket; the brief asked to cover the `sliceOf` path and the fix is the same
  helper, so it is converted too (also `arrayOf<Any?>(*arr, x)`). Mixed spreads into a Go variadic stay a diagnostic as before.
- Findings / open questions added to docs/open-questions.md: none; Q570 moved to docs/close_questions.md (resolved P-224).
- Verification: `./gradlew goldenTest -Pcase=` vararg_spread_widen (new), vararg_spread_widen_unsupported (new, diagnostics), vararg_any_box, vararg_spread_copy, args,
  go_nullable_vararg, type_param_value_to_any, type_param_vararg_iface, select_jumps, nullable_arrays, array_api, go_arrays: all PASS, no existing golden `.go`
  changed; `./gradlew launcherSync`: gokt/ unchanged; `./gradlew e2eTest -Pcase=` go_generic_structs, bubbletea_showcase (Go variadic spreads): PASS. Full gate by
  the sentinel.
