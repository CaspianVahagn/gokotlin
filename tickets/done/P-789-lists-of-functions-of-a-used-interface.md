# P-789 · A `List<() -> T>`, `Lazy` or `ArrayDeque` in an override with `T` = `Unit`

| Field | Value |
|---|---|
| Stage / WP | follow-up of P-696, P-784 |
| Depends on | — |
| Route | drone |
| Spec | ADR-0003, addendum P-662 / P-784 |

## Goal
An override with `T` = `Unit` whose interface is used as a type can read a list, map, `Lazy` or `ArrayDeque` of functions, as it can read an array since P-784.

## Repro
```kotlin
interface D<T> { fun all(fs: List<() -> T>) }
class DU : D<Unit> { override fun all(fs: List<() -> Unit>) { for (f in fs) f() } }
fun main() { val d: D<Unit> = DU(); d.all(listOf({ println("a") })) }
```
`unsupported: a List<() -> T> with T = Unit as List<() -> Unit>` at the loop, also for `fs[0]()` and `fs.size`. The same with `Map`, `MutableList`, `Collection`, `Iterable` and a class `Box<X>` of the program. With `Lazy<() -> T>` (`d.all(lazy { { println("a") } })`) and `ArrayDeque<() -> T>` it is an **internal error** (Go that does not type-check). 0.20.0-alpha has an internal error for all of them.

Also here (review of P-784): a member called on a type parameter with the interface as its bound. The array is made in place and still reported, and the way out in the message (`x.map<() -> Unit, () -> T>`) names a type that is not known there. 0.20.0-alpha has an internal error.
```kotlin
interface B<T> { fun go(fs: Array<() -> T>): Int }
class B1 : B<Unit> { override fun go(fs: Array<() -> Unit>): Int { fs.forEach { it() }; return fs.size } }
fun <H : B<Unit>> bound(h: H): Int = h.go(arrayOf({ println("bound") }))
fun main() { println(bound(B1())) }
```

## Scope
- in: the parameter and result of the override read as they are, the argument made as the declaration needs it; a diagnostic where that cannot be
- in: the receiver `h: H` with `H : B<Unit>`, for arrays too
- out: other arrays (P-784); interfaces that are never used as a type (P-784, they keep Kotlin's types)

## Acceptance criteria
- [x] goldens for the types above: values, or a diagnostic with a way out that was run; no internal error
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
`UnitMembers.apply` marks these types only before code generation, so the lowered loops still have Kotlin's types; `ArrayVariables` marks arrays earlier. `/var/tmp/p784r/m/z.py` has the probes (`z_u_*`).

## Completion note
- Date: 2026-12-28
- Summary: `ArrayVariables` gives not only arrays but every value that holds functions with the result `struct{}` (a list, a map, a `Lazy`, an `ArrayDeque`, an object of the program) its Go type before the loops are lowered, and each member read from it the type that its declaration has for that receiver; the lambda of a stdlib function that stays a Go call gets the same element type. `WiderClassArguments` makes `listOf({ .. })`, `lazy { .. }` and `Box({ .. })` for such a declaration. `receiverAs` (`Generics.kt`) finds the class of a receiver `h: H` through the bounds of `H`. What cannot be one is a diagnostic: an existing value in either direction (`IrToGo.unitHolderProblem`, `classProblem`), and `fs.removeAll(p)` with a function value.
- Deviations: none; addendum in ADR-0003. A `Sequence` keeps Kotlin's type and is converted lazily, as before.
- Findings: `===` of two references to one `ArrayDeque` is false (reported to the sentinel, no ticket number was free).
- Goldens: `unit_type_argument_lists`, `unit_type_argument_lists_way_out`, `unit_type_argument_lists_unsupported`, `unit_type_argument_bound`. `unit_type_argument_arrays_unsupported` lost one message: `val k: List<() -> Unit> = fs.toList()` works now.
- Verification: 344 related goldens dev (343 passed; the one that failed is `unit_type_argument_arrays_unsupported`, adapted and green since) and `--prod` (341 passed, 3 export cases skipped); the running goldens compared with the JVM, dev and `--prod`; `:compiler:backend:test` 53 and `:compiler:driver:test` 344, 0 failures (2 skipped). 522 probes of P-784 and 160 of its follow-up against `e755417e`: nothing that ran is refused, 46 more programs run. No full suite.
