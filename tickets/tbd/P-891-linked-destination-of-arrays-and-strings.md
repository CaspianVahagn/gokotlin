# P-891 · `linkedMapOf` as the destination of the functions of arrays and strings

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x (proposed) |
| Depends on | P-885 |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
`arrayOf("a").groupByTo(linkedMapOf<Int, MutableList<String>>()) { it.length }` compiles, as it does for a list.

## Scope
- in: in `ArrayFunctions.kt` and `CharFunctions.kt` the bound `M : MutableMap<in K, ..>` of `groupByTo` (one lambda), `associateTo`, `associateByTo`, `associateWithTo` and `toMap(destination)` becomes `MutableMapLike<in K, ..>`, as for `Iterable` and `Sequence`; the `groupByTo` with two lambdas has it since P-885
- out: -

```kotlin
fun main() {
    println(arrayOf("a").groupByTo(linkedMapOf<Int, MutableList<String>>()) { it.length }) // JVM: {1=[a]}
    println(arrayOf("a").associateTo(linkedMapOf<Int, String>()) { it.length to it }) // {1=a}
    println("ab".associateByTo(linkedMapOf<Int, Char>()) { it.code }) // {97=a, 98=b}
}
```

Today: "Argument type mismatch: actual type is 'LinkedHashMap<Int, MutableList<String>>', but 'MutableMap<in uninferred K ..>' was expected".

## Acceptance criteria
- [ ] A golden with each function and both kinds of map, compared with JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-885 (2027-01-01), in 0.22.7-alpha too.
