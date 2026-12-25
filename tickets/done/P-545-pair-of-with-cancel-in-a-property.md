# P-545 · A property that holds the pair of `withCancel()` does not compile

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
A Go function result with a named function type (`context.CancelFunc`) fits where the Kotlin function type is expected, also inside a `Pair`.

## Evidence (0.19.0-alpha; gokt-physics PH-032)
**Does not compile.**
```kotlin
class Job {
    private val context = background().withCancel()
    fun stop() { val (_, cancel) = context; cancel() }
}
```
`cannot use rt.MakePair(context.WithCancel(…)) (value of type *rt.Pair[context.Context, context.CancelFunc]) as *rt.Pair[context.Context, func()]`. A local with destructuring works.

## Scope
- in: every place that needs the type written: property, parameter, result, list element, `withTimeout` / `withDeadline`, other Go functions with a named function type or named basic type among several results
- in: `-duration` (`unaryMinus` of `Duration`, PH-034): `println(-(2.seconds))` prints as Kotlin does
- in: a better message for `f?.let { it() } ?: other()` with a `Unit` call (PH-033; now `unsupported: type kotlin.Unit?`), or its support where the value is not used (then it is an `if`)

## Acceptance criteria
- [x] Goldens for the evidence
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-25. `Pair` / `Triple` / `Result` of a Go call with a function or channel component names the component types (`rt.MakePair[..]`, `GoCalls.namedResultTypes`); stubs give signed named Go numbers `unaryMinus` (`launcher/StubGen.kt`, regenerated `gokt/`); a discarded `x?.let { f() } ?: g()` of `Unit` becomes an `if` (`lower/UnitElvisLowering.kt`), and the `Unit?` message names the `if`. Goldens `go_named_results_in_pair`, `elvis_of_unit_call`. Deviation: the diagnostic for a used `Unit?` value is followed by a second one for the `==`.

Verification: `./gradlew goldenTest` (875 pass, 4 header goldens then updated for `quiet=` and re-run); `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:checkStdlib launcherCheck` pass; `rt` gofmt, go vet, go test pass.

Review fix (2026-12-25): a used `Unit?` value is one error (the follow-up one for the `==` is gone).
