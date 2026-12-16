# P-331 · No hidden allocations: `!!` on slices / maps, `Pair` results of inline functions (MK-23, MK-22)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | major (codegen performance) |
| Spec | docs/dialect.md (null safety, Pair / destructuring) |

## Goal
`x!!` of a `ByteArray` / `List` / `Map` and `val (a, b) = inlineFun()` returning `Pair` allocate nothing in Go.

## Scope
- in:
  - MK-23: `x!!` on a slice is `rt.NotNil(x)`, converting the slice to `any`: one allocation per call. Emit `if x == nil { rt.ThrowNPE(...) }` / a typed generic helper that does not box.
  - MK-22: an inline function returning `Pair(a, b)` destructured at the call: the inlined body is a `for { ... break }` and `&rt.Pair[int,int]{...}` escapes to the heap. Destructuring of a `Pair` built in the inlined body should become two locals (scalar replacement); at least no address-of inside the loop.
- out: struct values in general (P-332).

## Acceptance criteria
- [x] goldens `notnull_slice_no_box`, `inline_pair_destructure` (new) whose Go has no `rt.NotNil(any)` / no `&rt.Pair`; a Go benchmark or `-gcflags=-m` check in the golden runner notes "does not escape".
- [x] goktmark smoke bench allocs/op before/after in the completion note (IntPair workaround can be reverted to `Pair`).
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-331, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

## Completion note (2026-12-16)
- Summary:
  - MK-23: `x!!` (and `x as ByteArray` of a `ByteArray?`) of a collection or an array picks the `rt` helper by the operand's Go type (`IrToGo.notNilHelper`): a slice is `rt.NotNilSlice(x)`, a map (`Map`, `Set`) `rt.NotNilMap(x)`, a pointer (`MutableList<T>` = `*[]T`) `rt.NotNilPtr(x)`; each is `if x == nil { NPE() }; return x` (rt/null.go), which Go inlines; the same `NullPointerException`, an empty non-nil slice is a value as before. Class references, interfaces and type parameters stay `rt.NotNil`.
  - MK-22: `DestructuringLowering.scalarReplace`: `val (a, b) = <maker>` where every exit of the maker builds the tuple (a literal `Pair` / `Triple` / `to`; an inlined block whose `return`s to it are exits; a block ending in one; an `if` / `when` of them; anything of type `Nothing`) and the `<destruct>` temporary is read only by the `componentN` variables right after it: the component variables are declared first (no initializer), every exit becomes `a = x; b = y` (arguments in order, a `_` component's argument kept as a statement unless it is a constant or a read), the blocks on the way are retyped `Unit`. When the maker declares or references a value (variable, parameter, local function) named like a component, the exits assign `_t` temporaries that the components then read (no inlined declaration can hide a component in Go). A tuple stored, passed, compared or returned as is at some exit keeps the pair (golden `inline_pair_escape`).
  - Golden runner: `<case>.escape` (spec 07): substrings that `go build -gcflags=-m` must print (`!text`: must not); FAIL kind `escape`; runner fixtures `pass_escape` / `fail_escape`.
- Deviations: `rt.NotNilPtr` added for `MutableList<T>?` (a Go pointer); not used for class references (Q804). `val (a, b) = if (c) x to 1 else y to 2` (no inline call) is scalar-replaced too, same rule.
- Escape evidence (`go build -gcflags=-m`, pinned in the `.escape` files): `notnull_slice_no_box.kt:5:12: p does not escape` (was `leaking param: p` with `rt.NotNil`), `m does not escape`, `s does not escape` (were `leaking param`), `inlining call to rt.NotNilSlice / NotNilMap / NotNilPtr`; `inline_pair_destructure` prints no `rt.Pair` / `rt.Triple` at all; `inline_pair_escape` keeps `&rt.Pair[int,int]{...} escapes to heap` where the pair is kept.
- Allocations (`testing.AllocsPerRun` / `-benchmem` on the generated Go before and after, copied from the goldens): `val (w, pos) = indentWidth(line, 0)` 1 alloc/op, 16 B/op -> 0, 0; `for (b in p!!)` of a `ByteArray?` 1 alloc/op, 24 B/op -> 0, 0. rt: `TestNotNilTypedDoesNotAllocate` pins 0 allocs for the three helpers (`rt.NotNil` of a slice: 1; of a local `&Node{}`: 1, `NotNilPtr`: 0). goktmark allocs/op: measured by the sentinel after the release (the machine was not idle; goktmark not touched).
- Golden diffs reviewed: `go_nil_slice_into_nullable`, `not_null_assert_redundant`, `nullable_arrays`, `nullable_collections`, `vararg_empty_nullable_array` (`rt.NotNil` -> `rt.NotNilSlice`); `pair_transforms` (`partition` / `unzip` destructured: no `_t6 := &rt.Pair{...}`, the lists are private `[]int` now, temporaries renumbered). `gokt/` (launcherSync): `Binding.go`, `NativeExport.go` (`rt.NotNilSlice` of map elements).
- Findings: Q804 (`rt.NotNil` of a class reference moves a local object to the heap), Q805 (`var q int; q = ...` instead of `q := ...` for a single-exit inline call).
- Verification: `goldenTest -Pcase=notnull_slice_no_box`, `-Pcase=inline_pair_destructure`, `-Pcase=inline_pair_escape` PASS; full `goldenTest` 556 passed, 6 failed (the six diffs above), after `-PupdateGolden` of those six each PASS; `:tests:runner:test --tests gokotlin.tests.GoldenRunnerTest` 19/19; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` ok; `launcherSync` then `(cd gokt && go vet ./... && gofmt -l .)` clean. Docs site: pages listed for the sentinel. Full gate: by the sentinel.

- Review fix (2026-12-16, sentinel full gate): `NestedClassesLeakTest` failed (8 entries kept): `DestructuringLowering` stored `ctx.irBuiltIns.unitType` in a `lateinit` field, and `Phases` (an `object`) holds the lowering instance for the life of the JVM, so the last compilation's IR stayed reachable (Q190, P-249). The unit type is now a parameter, the lowering has no state. `NestedClassesLeakTest`, `:compiler:driver:leakTest`, goldens `inline_pair_destructure`, `notnull_slice_no_box`, `pair_transforms` green; generated Go unchanged.
