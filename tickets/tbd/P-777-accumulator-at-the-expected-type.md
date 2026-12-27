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
- [ ] The program above prints what JVM Kotlin prints, normal and `--prod`, without `rt.WidenList`; a golden holds it
- [ ] The Go of a call whose types already agree is unchanged
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
A rule on the IR before the merge of P-138 (`HoistedNames`), not a list of stdlib functions: the local is fresh, its uses are the writes and one read. The elements must convert (`elementWidenProblem` is false), otherwise leave it as it is.
