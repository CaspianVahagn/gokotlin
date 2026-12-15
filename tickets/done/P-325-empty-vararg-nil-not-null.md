# P-325 · **Silently wrong.** An empty `vararg` array is a nil Go slice that a nullable array reads as `null` (MK-17)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | major (codegen: arrays / nullability) |
| Spec | docs/dialect.md (varargs, arrays, null safety) |

## Goal
An empty `vararg` array assigned to an `Array<T>?` stays non-null: `ppOpts = opts; ppOpts!!` must not throw when no argument was passed.

## Scope
- in: the nil-vs-null representation of arrays (and `ByteArray` / primitive arrays) that came from an empty `vararg`, `arrayOf()`, `emptyArray()`; every place a nullable array is tested against null (`!!`, `?.`, `?:`, `== null`, smart casts).
- out: lists (not affected, check and say so in the completion note).

## Acceptance criteria
- [x] goktmark repro: `fun f(vararg opts: Int) { var a: IntArray? = null; a = opts; println(a!!.size) }` with `f()` prints `0` (today a NullPointerException); the same for `Array<String>`, `ByteArray`.
- [x] golden `vararg_empty_nullable_array` (new) covering assignment, `!!`, `?.size`, `?: x`, `== null`.
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: edits handed to the sentinel; full gate by the sentinel)

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-325, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

## Completion note
- Date: 2026-12-15
- Summary: the ADR-0019 invariant (every array the program makes is non-nil) had two holes. (1) A Kotlin `vararg` is a Go variadic, and Go passes nil for a call without vararg arguments (also from Go code and through an interface). New `codegen/EmptyVarargs.mayShowNil` decides per function whether its body may let the vararg reach a place where nil reads as `null`; then the function starts with `if opts == nil { opts = []int{} }` (`IrToGo.varargEntry`, a `ClassHost` member, prepended in `functionBody0` and in the plain, inherited/`init` and value-class constructors; `//line` of the parameter; `[]T{}` of zero length does not allocate). The analysis is conservative: harmless are `xs[i]`, `xs[i] = v`, `xs.size`, the range loops of the loop lowering, an argument in a non-null array/list parameter of a stdlib `@GoIntrinsic` whose result is a scalar, an element (`$0[$1]`) or a fresh copy (`append($R{}, ...)`: `toList`, `copyOf`), `xs.asList()` (the `$0` view the inlined `joinToString` / `map` / `filter` / `forEach` start with) when that list is used harmlessly, a `val` alias of one of these with a non-null array/list type, and the spread `*xs` into a function with a body (it normalises its own vararg) or a Go function (Go passes nil for no arguments itself). Everything else (store, return, user-function argument, capture, `listOf(xs)`, a nullable parameter such as `==`) emits the check. (2) A leading spread copy in a slice literal was `append([]T(nil), xs...)`, nil for an empty `xs`: `intArrayOf(*empty)` / `arrayOf(*empty)` read as `null`. `IrToGo.sliceOf` now writes `append([]T{}, xs...)`.
- What each producer does now (checked by running the generated Go): empty `vararg` -> `[]T{}` on entry where needed (was nil); `arrayOf()` / `intArrayOf()` -> `[]T{}`; `arrayOf(*empty)` / `intArrayOf(*empty)` -> `append([]T{}, empty...)`, non-nil (was nil); `ByteArray(0)` -> `make([]int8, 0)`, non-nil; `copyOf()` / `toList()` / `toTypedArray()` -> `append([]T{}, ...)`, non-nil; `"".toByteArray()` / `"".toCharArray()` -> non-nil; `emptyArray()` is still an unresolved reference (MK-14, P-335). A Go function returning a nil `[]byte` bound as a non-null `ByteArray` (`bytes.TrimSpace` of only spaces): reads as empty, but `null` once stored in a `ByteArray?` -> not changed here (it is a Go value, not an array the program makes), Q793. Lists: not affected by the vararg (a vararg is always an array; `listOf(*xs)` is a diagnostic); `listOf()`, `emptyList()`, `toList()` of an empty array are non-nil (checked).
- Deviations from ticket/spec (+ ADR link): none; ADR-0019's invariant is kept (its rejected alternative, a conversion at every widening, was not taken). The goktmark workaround (`// MK-17` in `parser/Parser.kt`, README row) is not touched: goktmark is read-only for this ticket; remove it and re-run `scripts/parity.sh` when the fix is released.
- Findings / open questions added to docs/open-questions.md: Q793 (a nil slice result of a Go function bound non-null widens to `null`).
- Docs: `docs/dialect.md` (vararg bullet of S1-06, nullable arrays in the nullable-collections bullet); CHANGELOG Unreleased / Fixed. Docs-site edits listed for the sentinel.
- Verification: new golden `vararg_empty_nullable_array` (goktmark shape: options storing `IntArray` / `Array<out String>` / `ByteArray` varargs in nullable properties, then `!!`, `?.size`, `?: x`, `== null`, `!= null`; the ticket repro with a lambda-written local; return, pass to a non-null parameter, capture, constructor `vararg val` + nullable property, interface override; a forwarding spread and a read-only function without the check; `intArrayOf(*empty)`, `arrayOf(*arrayOf())`, `intArrayOf()`, `arrayOf()`, `ByteArray(0)`, `copyOf()`) PASS. Updated goldens: `args`, `vararg_eval_order` (`append([]T{}, xs...)` leading spread), `array_collection_ops` (`run` uses its vararg in ways the analysis does not know: check added), `stdlib_gaps_p231` (`bytes` returns its vararg: check added). Every golden whose source has a `vararg` or a spread (39 cases) plus `nullable_arrays`, `nullable_collections*`, `bytearray_view`, `go_bytes_bytearray` PASS by `-Pcase`. `./gradlew :compiler:backend:test` PASS. `./gradlew launcherSync`: `gokt/` unchanged. Full gate left to the sentinel.

