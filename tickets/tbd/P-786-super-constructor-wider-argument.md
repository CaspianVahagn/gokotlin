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
- [ ] The program of the evidence prints what JVM Kotlin prints, normal and `--prod`; golden
- [ ] Definition of Done (CLAUDE.md) satisfied
