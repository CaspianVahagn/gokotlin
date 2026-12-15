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
- [ ] goldens `notnull_slice_no_box`, `inline_pair_destructure` (new) whose Go has no `rt.NotNil(any)` / no `&rt.Pair`; a Go benchmark or `-gcflags=-m` check in the golden runner notes "does not escape".
- [ ] goktmark smoke bench allocs/op before/after in the completion note (IntPair workaround can be reverted to `Pair`).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-331, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).
