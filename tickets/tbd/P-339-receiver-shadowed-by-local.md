# P-339 · **Silently wrong.** A local named like the receiver inside an inline receiver lambda hides the receiver (Q794)

| Field | Value |
|---|---|
| Stage / WP | post-POC (found in P-327, goktmark index P-324) |
| Depends on | — |
| Route | major (lowering) |
| Spec | docs/dialect.md (scope functions, inline functions) |

## Goal
`fun f(w: Out) { w.apply { val w = Out("inner"); write("x") } }` writes to the outer `w`, as in Kotlin (today the Go writes to the local: `inner: x`).

## Scope
- in: `ExpressionToStatementLowering.inlineCopies` / `copyIsAlias` replace a temporary that copies a `val` or parameter by that value at every read, without checking that a same-named declaration hides the name at the read. Apply the `declares(rest, name)` check that `ReturnableBlocks` has (or rename the shadowing local). Check `apply`, `with`, `run`, `also`, `let` and user inline functions with receiver lambdas, nested lambdas, a shadowing `var`, a shadowing parameter of a nested lambda.
- out: —

## Acceptance criteria
- [ ] golden `inline_receiver_shadowed_by_local` (new): every shape above prints what Kotlin/JVM prints (output verified by hand against Kotlin semantics).
- [ ] existing scope-function and readable-names goldens unchanged unless a shadowing case was wrong before (list them).
- [ ] Definition of Done (CLAUDE.md) satisfied.
