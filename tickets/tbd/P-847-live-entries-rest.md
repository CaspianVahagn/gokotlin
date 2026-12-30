# P-847 · Live map entries: the three forms that are left

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.3 |
| Depends on | P-845 |
| Route | major |
| Spec | compiler/backend `LiveMapEntries`, `MapWrites` |

## Goal
`e.value` after a write to the walked map is the new value in every form, as on the JVM.

## Scope
Silently wrong, normal and `--prod`, without any object; here always `x`:

```kotlin
val t = mutableMapOf(1 to "x")
val top = t.map { e -> t[1] = "w"; e.value }                                                              // JVM [w]
fun put(m: MutableMap<Int, String>) { m[1] = "p" }
fun main() {
    println(top)
    val a = mutableMapOf(1 to "x"); println(a.asSequence().map { e -> a[1] = "w"; e.value }.toList())      // JVM [w]
    val m = mutableMapOf(1 to "x"); val f = ::put; m.forEach { e -> f(m); println(e.value) }               // JVM p, also in `for (e in m)`
}
```

- Probable causes (P-845): `LiveMapEntries` returns early when there is no function around; `MapWrites.effect` knows `kotlin.Function*` and not `KFunction`; `asSequence()` has no walk of the map in the function
- in: a list of all forms that walk a map, checked once against the JVM, so that this is the last ticket about it

## Acceptance criteria
- [ ] Goldens with the forms; the output is the one of the JVM, normal and `--prod`
- [ ] No existing golden without a write to the map changes
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
