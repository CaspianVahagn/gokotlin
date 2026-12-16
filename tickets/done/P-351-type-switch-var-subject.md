# P-351 · An assignment to a `var` `when` subject inside an `is` branch writes the type-switch binding (Q820, silently wrong)

| Field | Value |
|---|---|
| Stage / WP | post-POC (found in the P-344 review) |
| Depends on | — |
| Route | major (codegen of `when` with `is` branches) |
| Spec | docs/dialect.md (`when`, smart casts) |

## Goal
`var v: Any = 1; when (v) { is Int -> { v = v + 1 } else -> {} }; println(v)` prints `2`, as in Kotlin.

## Scope
- in: a `when (v)` with `is` branches on a `var` subject (local, parameter copy, property read) that the branches both read as the smart-cast type and assign. Today the Go is `switch v := v.(type)`, so an assignment in a branch writes the binding (`after 1` instead of `after 2`), and an assignment of another type (`is String -> v = v.length`) is a Go compile error. Fix: when a branch assigns the subject variable, bind the narrowed value to a fresh `_t<n>` (or no binding and an assertion per use) so `v` stays the outer variable. Also check `if (v is Int) { v = ... }` chains and nested `when`, and that a `val` subject keeps today's readable `switch v := v.(type)`.
- out: —

## Acceptance criteria
- [x] golden `when_is_var_subject_assign` (new): the reproducer of Q820, the other-type assignment, an assignment followed by a read in the same branch, a `val` subject unchanged (readable form kept).
- [x] Affected goldens reviewed: only `var` subjects that are assigned in a branch change.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Q820 (reproducer, probe results in the P-344 completion note, "Review round").

## Completion note (2026-12-16)
- `IrToGo.typeSwitchStmt`: per `when`, the branches that assign the subject variable are found on the IR (`assignsSymbol`: any `IrSetValue` of the subject's symbol in the branch result, lambdas, local functions and local classes included). If any branch assigns it, the binding is a fresh `_t<n>` instead of the subject's own name (which shadowed the `var` in every case, so an assignment wrote the binding: also in an `else` branch next to a narrowing branch). The assigning branch itself does not narrow through the binding (it would read the value from before the assignment); its smart casts go through the generic smart-cast path, an assertion per use on the variable (`v = v.(int) + 1`, `rt.AsStruct[slog.Attr](v, ...)` for a Go struct case), and any narrowing of an enclosing `when` on the same subject is hidden for its body. Kotlin only smart-casts a read where the value assigned last has the type, so each assertion holds. A `val`, a parameter, or a `var` that no branch assigns keeps `switch v := v.(type)` (no golden diff). Before: the Q820 reproducer printed `after 1`, `is String -> v = v.length` was the Go compile error `cannot use len(v) (value of type int) as string value`.
- `if (v is T) { v = ...; ... }` on a `var` and subjectless / mixed `when`s were already right (`narrowingTest` narrows only `val`s and parameters: the reads assert per use); covered in the golden (`inLambda`, `nullable`). A `when (prop)` on a property is not affected: Kotlin does not smart-cast a `var` property, and a `val` cannot be assigned.
- Golden `when_is_var_subject_assign` (new): the Q820 reproducer, another-type assignment, reads after the assignment (incl. a comparison without a cast node and `v++`), one branch assigning next to narrowing branches, an assigning `else`, a sealed class subject, a loop, a nested `when` on the same subject, an assignment inside an inlined lambda, a Go struct case (`slog.Attr`), a nullable subject set to null, and the unchanged readable forms (`val` subject, `var` only assigned after the `when`).
- `docs/dialect.md` (type switch section): one bullet. Docs site: the matching page (`guide/` when / type switch) needs the same line at the next docs pass (not edited here, per the brief).
- Deviations: none. Findings: none new. Q820 moved to `docs/close_questions.md`.
- Known limit: a branch that reads the narrowed value only before its assignment also asserts per use (`v.(int)`) instead of reading the binding: correct, slightly less readable.
- Verification: `goldenTest -Pcase=when_is_var_subject_assign` PASS; full `goldenTest` 570 passed, 0 failed (no existing golden changed); `:compiler:driver:test --tests gokotlin.driver.NestedClassesLeakTest` PASS; `launcherSync` leaves `gokt/` unchanged.
