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
- [x] The program above gives the result of JVM Kotlin, normal and `--prod`; a golden holds it
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Tried in P-768 and taken back: not merging a `Pair`, `Triple` or `Map.Entry` whose Go type differs makes all but the `!!` case right. It is not only a gain: a program that works today because it reads only what needs no conversion (`q[0].area()`, `p.first`) then copies the list or the tuple once, and one whose value has no conversion (`val p: Pair<Iterable<Int>, Int> = m.values.first(); p.second`) becomes a diagnostic. Decide that first, and measure the copy.

## Completion note
- Date: 2026-12-27
- Summary: the `val` and the result variable of the inlined call are one Go variable only where their Go types are the same (`IrToGo.isOneLocal`, asked before the Go names are made with `TypeMapper.withIdentityNames`); otherwise the result keeps its own name and the `val` converts it as `val x: B = a` does. `x!!` has the type of its operand (`NotNullTypes`). It was not only an internal error but **silently wrong**: `val s: Shape? = xs.firstOrNull { .. }` without a match was a typed nil (`s == null` false for a copy, in a property, a list, an `Any?`). `SingleUseTemporaries` compares the type arguments already and is unchanged. Golden `val_of_inlined_call_converted`.
- Decision (Notes): the simple consistent conversion. `val a: List<Shape> = xs.map { Sq(it) }` copies once, as `return xs.map { Sq(it) }` did; `val c: Map<Int, Shape> = xs.associateWith { Sq(it) }` is the diagnostic that `val c: Map<Int, Shape> = squares` is. P-777 removes both where the list or map is fresh. [ADR-0021](../../docs/adr/0021-generics-representation-p17.md), amendment.
- Cost: of the 287 affected goldens, `callable_reference_lambda` gains a copy (`val bases: List<Base> = ..map(::Derived)`: one `rt.WidenList`), `map_entries_values` two names without a copy, `sequence_with_index` and `range_until_least_value` a boxed value. The Go of eight sample projects (goktmark, genki, nats-gokt, gokt-mqqt, gokt-realword, gokt-physics, gokt-1brc, eva-ui-task-manager) is byte for byte the same (compared before the last changes to `CollectionBounds`), so no benchmark was run.
- Findings: P-777, P-778, Q1481.
- Verification: the program of the ticket and generated programs against JVM Kotlin, normal and `--prod`, without a difference where they compile: 5294 functions (39 pairs of an `A` and a wider `B`, 44 inlined calls that give the value) and 955 with the value as a `var`, a property, a parameter of an inline function, a component, in nested scopes. The kinds that fail do so with a plain `val x: B = a` on `4756df7e` too: P-778 and Q1481. Unit tests of backend (53), driver (343, 2 skipped), frontend-bridge (74); `checkStdlib`; `launcherSync` (no change in `gokt/`). After the last change (`casts=` in library headers) the backend tests and the 39 header and library tests of the driver again. 287 affected golden cases, normal and `--prod`, green after those four were updated, and the four new ones; all other goldens and debug cases were compiled with the final compiler and compared with their `.go` only (no `go vet`, no run): no further difference. Not run: the full suites, e2e, benchmarks (gate, P-754).
