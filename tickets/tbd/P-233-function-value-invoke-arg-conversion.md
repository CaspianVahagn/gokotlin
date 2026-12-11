# P-233 · Invoking a function value with a `(Long?) -> R` parameter does not convert the argument (GK-074)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | `IrToGo.callArgs` / `argAs` (P-221), the `invoke` path of function-typed values |

## Goal
`val f: (Long?) -> String = { ... }; f(n)` with `n: Long` is `f(rt.Ptr(n))`, as an ordinary call with a nullable parameter is.

## Scope
- in: every argument conversion that ordinary calls get (`argAs`: nullable box, interface widening, `Any` erasure, `rt.Widen`, function adaptation) also on `invoke` of a function-typed value, a function-typed property, a parameter (`block(x)`), and `f?.invoke(x)`.
- out: suspend function types.

## Acceptance criteria
- [ ] `f(n)` for `(Long?) -> R`, `(Any?) -> R` with an `Int`, `(Shape) -> R` with a `Circle`, `(List<Any>) -> R` with a `List<Int>`: Go compiles and prints what Kotlin prints (golden)
- [ ] the same through a property `val cb: (Long?) -> Unit`, a parameter, and `cb?.invoke(n)`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Today `gokt build` is green and `go build` fails: `cannot use n (variable of type int64) as *int64 value in argument to f`. Verified on master.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
