# P-620 · A container of `S` where one of `T` is expected, `S : T`, is Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | P-587 |
| Route | major |
| Spec | ADR-0021 |

## Goal
A covariant container of a type parameter `S : T` goes where the container of `T` is expected, or is a diagnostic that names the copy.

## Evidence (reproduced in lane C and with master ccdba589, 2026-12-25)
Each of these is an internal error of `gokt` ("generated Go that does not type-check"):
```kotlin
fun <T, S : T> f(m: Map<String, S>): Map<String, T> = m        // map[string]S as map[string]T
fun <T, S : T> f(m: Iterable<S>): Iterable<T> = m              // rt.Iterable[S] as rt.Iterable[T]
fun <T, S : T> f(m: Array<S>): Array<out T> = m                // []S as []T
fun <T, S : T> f(m: List<List<S>>): List<List<T>> = m          // [][]S as [][]T
class Out<out A>(val a: A)
fun <T, S : T> f(m: Out<S>): Out<T> = m                        // *Out[S] as *Out[T]
```
`List<S>`, `List<S>?`, `MutableList<S>` as a `List<T>`, `Sequence<S>`, `Pair<S, Int>` and function types work (P-570, P-587). Found by P-587.

## Scope
- in: the forms above, as an argument, a result, a `val` and a property
- in: a copy only where Kotlin's program cannot see it: an `Array` is written through its other name, so a diagnostic there
- out: `MutableList<S>` as a `MutableList<T>` (no Kotlin conversion)

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, and one with the diagnostics
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-26
- Summary: `IrToGo.boundedContainer` finds a container of `S` where one of `T` is expected (also nested, and through a supertype). `Iterable<S>` / `Set<S>` as `Iterable<T>` is the view `rt.WidenIterable`, a spread of `Array<S>` into `vararg T` a `rt.WidenList`; everything else is a diagnostic that names the copy. Besides the forms of the ticket, `B<S>?` as `Box<T>?` and `Pair<List<S>, Int>` as `Pair<List<T>, Int>` compiled and panicked at run time; they are diagnostics now.
- Deviations from ticket/spec: no map is copied implicitly (as for `Map<K, Double>` as `Map<K, Double?>`, P-122), also not a new literal with explicit type arguments (`mapOf<String, S>(..)`). `List<S>` as `List<T>` stays the copy of P-587.
- Goldens: `type_parameter_bounded_container`, `type_parameter_bounded_container_errors`.
- Verification: output equal to JVM Kotlin, normal and `--prod`.
