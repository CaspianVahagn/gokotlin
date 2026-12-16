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
- [ ] golden `when_is_var_subject_assign` (new): the reproducer of Q820, the other-type assignment, an assignment followed by a read in the same branch, a `val` subject unchanged (readable form kept).
- [ ] Affected goldens reviewed: only `var` subjects that are assigned in a branch change.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Q820 (reproducer, probe results in the P-344 completion note, "Review round").
