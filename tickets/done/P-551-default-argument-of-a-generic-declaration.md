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
- [x] Golden with the output of JVM Kotlin, also from a library package and with a data class `copy`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: a copied default gets the type arguments of the call (`DefaultArgsLowering.instantiate`): those of the call itself, of the class of a constructor, and of the receiver's class for a member. One that the default needs and the call does not know is a diagnostic. A default is looked up through overridden and inherited declarations (`withDefault`), which closes Q581 and the first example of Q1241.
- Deviations from ticket/spec (+ ADR link): none; the inherited default is an addition that the constructor and interface forms of the ticket needed.
- Findings / open questions added to docs/open-questions.md: none; P-581 (an anonymous object in a default that reads a parameter), found with P-550.
- Verification: goldens `default_arg_type_parameters`, `default_arg_type_parameters_packages` (library header), `default_arg_type_parameters_unsupported`; related goldens (defaults, overloads, headers, vararg, data classes); output equal to JVM Kotlin.
- Docs site: not changed in this lane (shared sources in `../gokotlinDocs`); the text for its pages is in the report to the sentinel.
