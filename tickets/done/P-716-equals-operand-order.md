# P-716 · **Silently different.** `contains` and `indexOf` of an `Iterable` or `Sequence` ask the wrong side when `equals` is not symmetric

| Field | Value |
|---|---|
| Stage / WP | S2, 0.21.0-alpha |
| Depends on | P-712 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
The same operand's `equals` is called as on the JVM, or the owner decides that the difference stays (CHANGELOG, Won't fix).

## Evidence
Found by P-712, 2026-12-27 (probe `p712/v`). The members of `List` and `Set` ask the right side; these inline functions of the stdlib ask the other one: `contains`, `indexOf`, `lastIndexOf` of an `Iterable` or `Sequence` (`x.equals(element)` on the JVM, `element.equals(x)` in gokt), `containsValue` of a map (the same), `list - element` (`element.equals(x)` on the JVM). Seen only with an `equals` that is not symmetric (against its contract), or that prints or counts:

```kotlin
open class P
class A : P() { override fun equals(other: Any?) = other is P; override fun hashCode() = 0 }
class B : P() { override fun equals(other: Any?) = other is B; override fun hashCode() = 0 }
fun <T> has(xs: Iterable<T>, x: T) = xs.contains(x)
println(has(listOf<P>(B()), A()))             // JVM true, gokt false
println(sequenceOf<P>(B()).contains(A()))     // JVM true, gokt false
```

A program with a class whose `equals` does something for null already has the right side (`@AsksArgument`, `@AsksElements` in `stdlib/src/gokotlin/InternalHelpers.kt`, `lower/NullEqualsLowering.kt`).

## Scope
- in: the same swap for a class whose own `equals` is not provably symmetric (a data class and the usual `other is P && ...` are)
- out: a program without such a class: its Go stays

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, or the decision in CHANGELOG
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: in a program with a class that writes its own `equals`, the walks marked `@AsksArgument` turn their operands round after the inliner (`EqualsOrderLowering`), only where the static type reaches such an `equals`; `list - element` there is `gokotlin.internal.minusAsked` (also for the programs of P-712, which called the `Iterable` form).
- Deviations: the restriction is "classes with their own equals", not "not provably symmetric": no symmetry proof. Walks of numbers, strings and identity classes keep their Go.
- Limits: an `equals` of a precompiled library's class does not turn the order in the program's code.
- Findings: none.
- Verification: golden `equals_operand_order` (new), JVM comparison normal and `--prod`.
