# P-790 · **Silently wrong.** `===` of two references to one `ArrayDeque` is false

| Field | Value |
|---|---|
| Stage / WP | follow-up of P-499 |
| Depends on | - |
| Route | sentinel |
| Spec | ADR-0060 |

## Goal
`a === a` of an `ArrayDeque` is true, as on the JVM.

## Repro
```kotlin
class H(var p: ArrayDeque<Int>)
fun main() { val a = ArrayDeque(listOf(1)); println(a === a); val h = H(a); println(h.p === a); println(a !== h.p) }
```
printed `false false true`, in 0.20.0-alpha as well.

## Completion note
2026-12-28. `rt.Same` looked through every `viewOf`, and an `ArrayDeque` is one for `equals`, `hashCode` and `toString` (the list of its elements), so two new lists were compared. `objectOf` stops at a type that is an object of its own (`ownObject`). `===` of a deque no longer copies its elements. Test `TestSameArrayDeque`, golden `array_deque_identity` (same output as the JVM, dev and `--prod`). Found by the agent of P-789.
