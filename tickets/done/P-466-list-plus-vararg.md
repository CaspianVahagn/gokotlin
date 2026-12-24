# P-466 · `list + args` of a vararg adds the array as one element

| Field | Value |
|---|---|
| Stage / WP | S5 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (collections) |

## Goal
`List<T> + Array<out T>` appends the elements, as in Kotlin.

## Evidence (0.18.0-alpha, nats-gokt NG-018, reproduced)
```kotlin
fun f(vararg args: String) { val l = listOf("-a") + args; println(l); println(l.size) }
fun main() = f("x", "y")
```
Prints `[-a, [x, y]]` and `2`; Kotlin prints `[-a, x, y]` and `3`. **Silently wrong** without a declared result type; with one (`List<String>`) it is a type error ("actual List<Any>"). `stdlib/src/kotlin/collections/Transforms.kt:382` declares `plus(elements: Array<T>)`; a `vararg` is an `Array<out T>`, so `plus(element: T)` with `T = Any` wins.

## Scope
- in: `plus(elements: Array<out T>)`; the same check for the other collection operators and functions that take an array or a vararg (`plus` / `minus` of sets, `+=` and `addAll` of a mutable list, `removeAll`, `contentEquals`, ...): the parameter is `Array<out T>` wherever Kotlin's is; `kotlin.test.assertContains` (NG-017), missing.
- out: —

## Acceptance criteria
- [x] golden with the repro, a typed and an untyped receiver, an empty vararg and a primitive `vararg Int`
- [ ] nats-gokt `interop/NatsGoClientTest.kt`: the two workarounds are gone (after the release)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

**2026-12-24.** `List.plus(Array<out T>)`; new `List.minus(Array)`, `Set.plus(Array)`, `Set.minus(Array)`, `plusAssign` / `minusAssign(Array)` of `MutableList` and `MutableSet`, `MutableSet` and `MutableList` `removeAll` / `retainAll(Array)`; `List.minus(Iterable)`, `Set.plus(Iterable)`, `Set.minus(List)`, `Set.minus(Iterable)` (Q1142, was silently wrong for `List<Any>`); `-=` / `-` / `removeAll` remove every occurrence, as in Kotlin; `contentEquals` and `assertContentEquals` take `Array<out T>`; `assertContains` in `kotlin.test` (`Iterable`, `Set`, `Sequence`, `Array<out T>`, `Map` key, `Char` / text in a `CharSequence`, each with `message`).

A primitive `vararg Int` is an `IntArray`, for which Kotlin has no `plus` either: `listOf(0) + args` is a `List<Any>` of two elements on the JVM and here, and `args.toList()` appends the numbers (golden).

Open: the nats-gokt workarounds (second criterion) wait for a release. Not added: `Map` with a `vararg` of pairs (a compile error, not silent), `ignoreCase` and primitive-array / range forms of `assertContains`.

Verification: golden `list_plus_vararg`; `goldenTest` 749 passed (after the review too), `:compiler:backend:test` and `rt` tests ok.

