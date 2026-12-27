# P-777 · The list or map that an inlined stdlib function fills has the type of the `val` that takes it

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | P-771 |
| Route | major |
| Spec | ADR-0021 (widening), P-138 (the merge) |

## Goal
`val a: List<Shape> = xs.map { Sq(it) }` fills a `[]Shape` in the loop: no `[]*Sq` that is copied afterwards, and no diagnostic for a map.

## Evidence
Since P-771 such a `val` is converted as `val a: List<Shape> = squares` is (it was an internal error for most uses, and right only where every read of `a` happened to fit the narrower Go type):

```kotlin
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
fun main() {
    val n = listOf(1, 2)
    val a: List<Shape> = n.map { Sq(it) }               // result := []*Sq{}; ...; a := rt.WidenList[Shape](result)
    val c: Map<Int, Shape> = n.associateWith { Sq(it) } // unsupported: a MutableMap<Int, Sq> as Map<Int, Shape> (... copy it with ...)
    println("${a.sumOf { it.area() }} ${c.size}")
}
```

`n.map<Int, Shape> { Sq(it) }` has neither the copy nor the diagnostic today. The same for `return xs.map { Sq(it) }` and an argument, which copied before P-771 too.

## Scope
- in: the result local of an inlined call (`mutableListOf`, `mutableMapOf`, `mutableSetOf` with its `ensureCapacity`) that is only written (`add`, `set`, `+=`) in the inlined body and then read once, by a `val`, a `return` or an argument of a wider element or value type: declare it with that type and convert each element where it is stored (P-768 does that)
- out: an accumulator that the inlined body reads (`groupBy`, `sortedWith`, `distinct`), one that reaches a closure, a value that is not fresh (`m.values.first()`)

## Acceptance criteria
- [x] The program above prints what JVM Kotlin prints, normal and `--prod`, without `rt.WidenList`; a golden holds it
- [x] The Go of a call whose types already agree is unchanged
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
A rule on the IR before the merge of P-138 (`HoistedNames`), not a list of stdlib functions: the local is fresh, its uses are the writes and one read. The elements must convert (`elementWidenProblem` is false), otherwise leave it as it is.

## Completion note
- Date: 2026-12-27
- Summary: `lower/FreshCollectionTypes.kt`, a pass after `ReturnableBlocks`, gives the collection that an inlined body makes the type of the place that its value goes to: a variable, an assignment, a property, a result, an argument (also of a constructor), a `vararg` element, a default value, and the parts of `Pair(..)`, `Triple(..)`, `a to b` (`partition`). `IrToGo` converts each element where it is stored (P-768). It asks of the local: made by an empty-collection function of `kotlin.collections`, each use a store whose result is dropped or the one read of the value, nothing in a lambda, a local function or an object, and elements that convert at a store. Otherwise nothing of that collection changes. It names no function that fills a collection, so an inline function of the program counts too. Goldens `fresh_collection_types` (new) and, without their copy, `callable_reference_lambda`, `data_class_typed_members`, `iterator_narrower_result`, `widen_nullable_primitive_list`, `widening_copies`.
- Cost: none; the copy goes away. Of eight sample projects one changes: gokt-mqqt loses one `rt.WidenList`, the Go of the other seven is the same byte for byte. No benchmark.
- Not covered, converted as before: a collection that the body reads (`sortedByDescending`, `distinct`) or that a closure has, a result of an intrinsic that copies an existing list (`toMutableList()`), `val x: List<Shape> by lazy { xs.map { .. } }` (the lambda has the narrower type), `var l: List<Shape>; l += xs.map { .. }`.
- Deviations from ticket/spec (+ ADR link): none; [ADR-0021](../../docs/adr/0021-generics-representation-p17.md), amendment.
- Findings / open questions added to docs/open-questions.md: none
- Verification: against JVM Kotlin, normal and `--prod`, without a difference: the golden with the program of the ticket and three probe programs (165 printed lines: chains, `mapNotNull`, `associate*`, `flatMap`, `mapIndexed`, `mapValues`, `filterIsInstance`, `partition`, `buildList`, inline functions of the program, early and labelled returns, exceptions, the order of evaluation) and 1217 generated functions with the value of an inlined call in a wider place. The generated Go of all golden and debug cases was compared: only the five goldens above change. 311 related goldens in a dev build, 310 with `--prod` (one is no `--prod` case). Unit tests of backend (53), frontend-bridge (74) and driver (343, 2 skipped), `checkStdlib`, `launcherSync` (no change in `gokt/`). Not run: the full suites (`goldenTest`, `goldenProdTest`, `e2eTest`), they are the batch gate's.
