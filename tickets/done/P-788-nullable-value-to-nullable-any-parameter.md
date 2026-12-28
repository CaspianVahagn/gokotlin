# P-788 · A `String?` given to a parameter `T?` with `T` = `Any`: `rt.OptBox(rt.AnyOrNil(k))`

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | ADR-0021 (generic `T?`) |

## Goal
A nullable value whose Go form is a box (`String?`, `Int?`) can be given to a parameter declared `T?` whose `T` is `Any`.

## Evidence
Found by the probes of P-786, which does not touch the conversion of arguments:

```kotlin
class Box<T>(val v: T?)
fun <T> show(v: T?): String = if (v == null) "null" else "v=$v"
open class NCell<T>(val v: T?)
class N1(k: String?) : NCell<Any>(k)
fun main() {
    val k: String? = "k"
    println(Box<Any>(k).v)
    println(show<Any>(k))
    println(N1(k).v)
}
```

`gokt: internal error`: `in call to rt.OptBox, cannot infer T`. The argument is converted to `any` first (`rt.AnyOrNil(k)`) and then wrapped as if it were still the box `*string`.

A `Sq?` for `T` = `Shape` is right (`rt.OptNil(rt.IfaceOrNil[Shape](s))`), as is a non-null `String` (`rt.Some[any](k)`).

Way out that was run: `if (k == null) Box<Any>(null) else Box<Any>(k)`.

## Scope
- in: `IrToGo.toOpt` / `passedOpt` where the value has become an `any`: `rt.OptNil(rt.AnyOrNil(k))`; the same for `T` = `Any?`, `Comparable<..>`, `Number`, and for a result, a property and an assignment of the type `T?`
- out: values whose `T?` compiles today keep their Go

## Acceptance criteria
- [x] The program of the evidence prints what JVM Kotlin prints, for a value and for null (`== null` too), normal and `--prod`; golden
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-28
- Summary: `IrToGo.makeOpt` converts the value to the type argument first where that has a nil, and wraps by the converted value: `rt.OptNil(rt.AnyOrNil(k))`, `rt.OptNil(rt.BoxValue[Shape](s))`. `rt.OptBox` is for a box whose type argument has no nil (`Int?` for `Int`). Every place that makes a `T?` goes through it: argument, super constructor, property, assignment, result, receiver.
- Deviations: none; it is the rule ADR-0021 states ("At the boundary").
- Findings: none.
- Goldens: nullable_box_as_nullable_any, nullable_box_as_nullable_any_library (with a value class of several properties and `Duration?`, which the JVM does not have: its `.out` is written by hand).
- Verification: 114 related goldens (every one with `rt.OptBox`, `rt.OptNil` or `rt.AnyOrNil`), dev and `--prod`: 114 passed each, no existing golden changed; the Go of a probe of working `T?` calls is the same before and after; `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:test :stdlib:checkStdlib`: green (checkStdlib up to date). Full suites: the sentinel.
