# P-765 · A class made from a `compareBy { }` value has the Go type of the implementation: Go that does not type-check

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/adr/0021-generics-representation-p17.md |

## Goal
A generic class or function given a `Comparator` value has the type argument `rt.Comparator[T]`, whatever made the value.

## Evidence
Found by P-756, while running its way out (`class Key(val value: Comparator<Int>)` without a type parameter is right). The same on `5384d7d8`:

```kotlin
class Key<V>(val value: V)
fun main() {
    val c = compareBy<Int> { it }
    val a = Key(c)                      // also Key<Comparator<Int>>(c)
    println(listOf(a, a).size)          // JVM: 2
}
```

`internal error: cannot use a (variable of type *Key[rt.ComparatorFunc[int]]) as *Key[rt.Comparator[int]] value in array or slice literal`. Go infers the type argument from `c`, a `rt.ComparatorFunc[int]`.

## Scope
- in: constructors and generic functions whose Go type argument is inferred from a value of a concrete rt type (`ComparatorFunc`; look for others: `Iterable`, `Sequence`, `Iterator`, exceptions)
- out: `Comparator` as a key (P-756)

## Acceptance criteria
- [x] The result of JVM Kotlin (write the type argument, or declare the variable with the interface type)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `IrToGo.hasOwnGoType` tells when a Go value has another Go type than its Kotlin type (an interface of the program or of rt, `iter.Seq`, a channel direction); locals declared by such a value are remembered (`ownTyped`). Type arguments are written for them (`contradictsIface`, which knew `any` and the interfaces of the program only); a `var` and a variable of an enum entry are declared at their type; a `val` property keeps the short Go, its readers find the Go type from the declaration (`ownTypeProperty`). Goldens `generic_argument_of_rt_type`, `generic_argument_of_rt_type_coroutines`.
- Deviations from ticket/spec: none. Wider than the evidence: the same for `fun interface` lambdas, `Iterable`, `Iterator`, `AutoCloseable`, exceptions, sequences, `Job`, channels; `var e: Exception = IllegalStateException(..)` with a later value of another class was an internal error too.
- Findings: P-767 (`m.entries`).
- Verification: comparison programs against JVM Kotlin (normal and `--prod`), unit tests of backend, driver, frontend-bridge, `:stdlib:checkStdlib`, 317 related golden cases, `launcherSync` without a change. Full suites: with the gate (P-754).
