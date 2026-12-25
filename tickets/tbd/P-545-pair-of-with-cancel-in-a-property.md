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
- [ ] Goldens for the evidence
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
