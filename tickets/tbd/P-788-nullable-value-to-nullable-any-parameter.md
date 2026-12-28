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
- [ ] The program of the evidence prints what JVM Kotlin prints, for a value and for null (`== null` too), normal and `--prod`; golden
- [ ] Definition of Done (CLAUDE.md) satisfied
