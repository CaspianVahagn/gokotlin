# S3-23 · Generic user code over the standard library's inline functions (S3-13 follow-up)

| Field | Value |
|---|---|
| Stage / WP | S3-23 (follow-up) |
| Depends on | S3-13, S2-03 |
| Route | scout |
| Spec | docs/adr/0003-generics.md, docs/open-questions.md (Q66, Q60, Q99, Q71) |

## Goal
Let a generic user function call the stdlib's collection functions on its own type parameter: `fun <T, R> mapIt(xs: List<T>, f: (T) -> R) = xs.map(f)`, `xs.filter`, `xs.lastOrNull()`, `xs.sorted()` for `T : Comparable<T>`.

## Scope
- in: the stdlib `inline` functions that declare `reified` type parameters only because the inliner lost the Go type of a local (Q66) are declared without `reified` again, where the inlined IR now keeps `T`; the frontend error "Cannot use 'T' as reified type parameter" goes away; the `orderedGreater` / `orderedLess` intrinsics of `sortedBy` (Q71) become `rt.Compare`; the `element!!` workaround of Q99.
- out: new stdlib functions.

## Deliverables
- `stdlib/src/kotlin/collections/*.kt` – the `reified` markers that are no longer needed
- `tests/golden/generics_stdlib.kt` + `.out` + `.go` (new)

## Acceptance criteria
- [ ] `mapIt`, `keep`, `lastOrNullOf` and `sortedCopy` of a generic `T` compile and print the Kotlin result (golden `generics_stdlib`)
- [ ] `./gradlew check :stdlib:checkStdlib` green; no existing golden changes except where a `rt.Compare` replaces an intrinsic; Definition of Done (CLAUDE.md) satisfied

## Notes
S3-13 measured it: a user generic function that calls `xs.map { }` fails in the frontend with "Cannot use 'T' as reified type parameter".

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
