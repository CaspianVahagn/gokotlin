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
- [x] `f(n)` for `(Long?) -> R`, `(Any?) -> R` with an `Int`, `(Shape) -> R` with a `Circle`, `(List<Any>) -> R` with a `List<Int>`: Go compiles and prints what Kotlin prints (golden)
- [x] the same through a property `val cb: (Long?) -> Unit`, a parameter, and `cb?.invoke(n)`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Today `gokt build` is green and `go build` fails: `cannot use n (variable of type int64) as *int64 value in argument to f`. Verified on master.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `IrToGo.invokeArgs` (the `CalleeKind.Invoke` branch of `IrToGo.call`): the arguments of a call of a function value (`f(x)`, `f.invoke(x)`, `f?.invoke(x)`, a property `h.cb(x)`, a parameter `block(x)`, `x.ext()` / `ext(x)` of an extension function type, a callable reference `KFunctionN`, a function value read out of a list) are converted with `exprAs` to the parameter types of the receiver's function type (its `FunctionN` supertype via `Generics.supertypeOf`, substituted). So the same conversions as an ordinary call apply: `rt.Ptr` into a box, `rt.AnyOrNil` / typed constant / `rt.Erase` into `Any?`, `rt.IfaceOrNil` for a nil class as an interface, `rt.WidenList`, the `[]byte` view of a ByteArray (P-235), `*ml` of a MutableList as a List, an adapter closure for a function of another Go func type, `rt.Zero[T]()` for `null` in a generic declaration. Arguments stay in their order. A receiver whose function type is unknown (a star projection, a type parameter bounded by a function type) keeps the plain arguments as before. New golden `function_value_invoke_args` (expected output written by hand from Kotlin semantics; the Go output matches it).
- Deviations from ticket/spec (+ ADR link): none. `suspend` function types are out of scope and keep the plain arguments (a `suspend (Long?) -> Unit` invoked with a `Long` still fails `go build`).
- Findings / open questions added to docs/open-questions.md: none
- Verification: `./gradlew goldenTest -Pcase=function_value_invoke_args` pass; the related goldens (function types, `invoke`, lambdas, extensions, suspend, ByteArray boundary; 59 cases) run one by one: see report.
