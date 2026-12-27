# P-771 · A `val` that takes over the result variable of an inlined call keeps its narrower Go type: Go that does not type-check

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | major |
| Spec | ADR-0021 (widening), P-138 (the merge) |

## Goal
`val x: B = <inlined call that gives an A>` converts the value wherever `val x: B = a` does.

## Evidence
Found by P-768; the same on `28fdbb99`, each an internal error (`cannot use q (variable of type []*Sq) as []Shape value in argument to Take`):

```kotlin
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
fun take(q: List<Shape>) = q.sumOf { it.area() }
fun main() {
    val q: List<Shape> = mapOf(1 to listOf(Sq(2))).values.first()
    println(take(q))
    val n: List<Int?> = mapOf(1 to listOf(5)).values.first()
    println(n[0])
    val p: Pair<String, Int?> = mapOf(1 to ("x" to 1)).values.first()
    println(p.second)
    val c: Pair<String, Int?> = listOf("x" to 1, "y" to 2).maxByOrNull { it.second }!!
    println(c.second)
    val e: Map.Entry<String, Int?> = mapOf("x" to 1).entries.first()
    println(e.value)
}
```

With `--prod` also where the normal build is right: `println(q[0].area())` alone is `q[0].(*Sq)` on a `*Sq`; the same for `val b: Iterable<Shape> = mapOf(1 to Bag(..)).values.first(); b.sumOf { it.area() }`.

## Scope
- in: `nameHoistedAfter` in `ExpressionToStatementLowering` (its `sameGoType` compares the classes, not the type arguments), the same rule in `SingleUseTemporaries`, `x!!` of such a value (`NotNullTypes`: the call has the wider type, its argument the narrower)
- out: elements (P-768)

## Acceptance criteria
- [ ] The program above gives the result of JVM Kotlin, normal and `--prod`; a golden holds it
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Tried in P-768 and taken back: not merging a `Pair`, `Triple` or `Map.Entry` whose Go type differs makes all but the `!!` case right. It is not only a gain: a program that works today because it reads only what needs no conversion (`q[0].area()`, `p.first`) then copies the list or the tuple once, and one whose value has no conversion (`val p: Pair<Iterable<Int>, Int> = m.values.first(); p.second`) becomes a diagnostic. Decide that first, and measure the copy.
