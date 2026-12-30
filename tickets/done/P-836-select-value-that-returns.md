# P-836 · A `select` as a value whose cases all return

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.3 |
| Depends on | P-832 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`return select<Int> { onReceive(ch) { return it } }` compiles. Today: "`select` used as a value (it is a statement)". The form without the outer `return` works.

## Scope
- in: a `select` of the type `Nothing` or with cases that never give a value, as the value of a `return`, a `val` and an argument

## Acceptance criteria
- [x] Golden with the output of the JVM, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-832 (2026-12-29), an old gap.

## Completion note
- Date: 2026-12-30
- Cause: `ExpressionToStatementLowering` has rules for values that never complete, but skips a function in which it finds nothing to do, and `hasWork` did not look for a `select`. `return select<Int> { .. }` compiled only when the function had something else to lower. A `select` of the type `Nothing` counts as work now.
- `SelectValueLowering` asked only for the type `Nothing` of the value of a case. A case that ends in `if (done) break else continue` has the type of the `select`, which left `var v int; _ = v` in the Go. It asks `cannotComplete` now.
- Checked: 133 functions with a `select` whose cases return, throw, `break` or `continue` (as `return`, `val`, assignment, field, argument, operand, receiver, template, condition, branch, lambda result, in `try`, loops, inline and generic functions), normal and `--prod`. The raw `select` does not exist on the JVM: the expected output comes from the same program on the JVM with a small inline `select` that takes the first ready case.
- Still an error, with a new text: such a `select` as the channel or the sent value of a case of another `select` (`chan_unsupported`).
- Golden: `select_value_all_return`. `chan_unsupported` has one more function.
- Verification (2026-12-30, final code of the batch): `goldenTest` 1299 passed, 0 failed; `:compiler:backend:test` 60, `:compiler:driver:test` 359 (2 skipped, both benchmarks), `:stdlib:checkStdlib` green; `compareJvm -Pseed=1`: 990 programs compared, 976 the same, 6 refused as documented, 8 with a known difference, 0 new (10 were no valid Kotlin); `goldenProdTest` of the new and changed cases green; `go vet` and `go test` in `rt` green. The gate ran once for P-835, P-836 and P-825 together, not for each commit. The docs site was not changed (the brief leaves it to the coordinator).
