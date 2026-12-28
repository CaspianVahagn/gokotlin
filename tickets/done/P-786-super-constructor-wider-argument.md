# P-786 · `class AnyCell(k: String) : Cell<Any>(k)`: the super constructor call has no type argument

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | ADR-0003 (generics) |

## Goal
A super constructor call whose argument is narrower than the type argument of the supertype compiles.

## Evidence
Found by the probes of P-785; the same on `d90841e9` without it:

```kotlin
open class Cell<out T>(val v: T)
class AnyCell(val k: Int) : Cell<Any>("k$k")
class AnyCell2(k: String) : Cell<Any>(k)
fun main() { println(AnyCell(1).v); println(AnyCell2("z").v) }
```

`gokt: internal error`: `in call to initCell, type string of "k" + strconv.Itoa(k) does not match inferred type any for T`. Go infers `T` from the embedded `*Cell[any]` and from the argument; `initCell[any](..)` or `any(k)` settles it.

## Scope
- in: the calls of `init<Base>` in a constructor (also a secondary one, an `object : Cell<Any>("x")`, a base of a library), only where Go infers another type argument
- out: calls that infer it already keep their Go

## Acceptance criteria
- [x] The program of the evidence prints what JVM Kotlin prints, normal and `--prod`; golden
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-28
- Summary: the call of `init<Base>` gets explicit type arguments where an argument contradicts what Go infers from the embedded base (`ClassHost.baseTypeArguments`, `IrToGo.contradictsInference`, the decision of P-394 for ordinary calls). A constant, `null`, a value converted on the way and a `T?` (`rt.Some[any](k)`) contradict nothing, so those calls keep their Go. With it Q824: `ZeroValues.valueClass`, the message of `zeroValue<T>()` for a value class.
- Deviations: none. `typeArguments` itself is not called: without a receiver it would write type arguments that Go infers from the base.
- Findings: P-788 (a `String?` given to a `T?` with `T` = `Any`, also in ordinary calls).
- Goldens: super_constructor_wider_argument, super_constructor_wider_argument_library, zero_value_of_value_class_unsupported, zero_value_of_value_class_way_out.
- Verification: 96 related goldens (every one with an `init` function of a generic base, and the named groups), dev and `--prod`: 96 passed each, no existing golden changed; `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:test :stdlib:checkStdlib`: green (checkStdlib up to date). Full suites: the sentinel.
