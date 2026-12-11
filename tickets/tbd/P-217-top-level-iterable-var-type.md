# P-217 · A top-level `var` of an `Iterable` type is declared at the type of its first value (found in P-215)

| Field | Value |
|---|---|
| Stage / WP | compiler (collections, ADR-0021 follow-up), found in P-215 (Q564) |
| Depends on | — |
| Route | major |
| Spec | ADR-0021 (Q124), `IrToGo.backingVariable`, P-211 (the same for a local `var`) |

## Goal
A top-level `var x: Iterable<T> = listOf(...)` is a Go `var X rt.Iterable[T] = ...`, so a later `x = other` of another `Iterable` compiles.

## Scope
- in: `var kept: Iterable<Int> = listOf(); fun keep(xs: Iterable<Int>) { kept = xs }` is `var Kept = rt.SliceIterable[int]([]int{})` today and `Kept = xs` a vet error
  (`cannot use xs (variable of interface type rt.Iterable[int]) as rt.SliceIterable[int] value in assignment`, seen 2026-12-11 in P-215). `backingVariable` drops the
  declared type when the initializer is typed (`GoTyping.isTyped`), as the local `var` did before P-211. Check the same for a `var` property of a class (field type) and any
  other interface-typed top-level `var` whose initializer has a narrower Go type.
- out: P-215 (a `MutableList` as an `Iterable`, whose `rt.PtrIterable` already returns `rt.Iterable[T]`)

## Deliverables
- `compiler/backend`; golden case (output)

## Acceptance criteria
- [ ] the form above compiles and prints Kotlin's result; a top-level `val` keeps its short declaration where the Go types agree
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
P-211's `upcast` condition in the local-variable codegen (`v.isVar && TypeMapper.isIterable(v.type) && ...`) is the pattern.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
