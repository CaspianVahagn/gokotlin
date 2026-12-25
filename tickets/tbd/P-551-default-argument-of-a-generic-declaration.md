# P-551 · A default argument that names the type parameter of its declaration

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (default arguments) |

## Goal
A default value in a generic function or class whose Go needs a type argument written out compiles at the call.

## Evidence (reproduced with 0.19.0-alpha, found by P-510)
```kotlin
interface P<T> { fun next(): T }
class Z<A>(val xs: List<A>) : P<A> { override fun next(): A = xs.first() }
class Y<B>(xs: List<B>, val z: P<B> = Z(xs)) { fun n(): B = z.next() }
fun <B> yy(xs: List<B>, z: P<B> = Z(xs)): B = z.next()
fun main() { println(Y(listOf(5)).n()); println(yy(listOf(5))) }
```
The default is written at the call with the type parameter of the declaration: `NewY(_t1, NewZ[B](_t1))`, "undefined: B" (an internal error of the type check). The copied expression has to get the type arguments of the call.

## Scope
- in: functions, constructors, members of a generic class (the type arguments of the receiver), the exported helpers `<Fun>Default<Param>` (P-230)

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, also from a library package and with a data class `copy`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
