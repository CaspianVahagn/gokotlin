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
- [x] A golden with each function and both kinds of map, compared with JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-885 (2027-01-01), in 0.22.7-alpha too.

## Completion note

- Date: 2027-01-02
- Summary: the bound of the destination of `groupByTo` (one lambda), `associateTo`, `associateByTo`, `associateWithTo` and `toMap(destination)` is `MutableMapLike<in K, ..>` in `ArrayFunctions.kt` (object arrays through `ArraySource`; all arrays share it, no primitive-array variant has these functions) and in `CharFunctions.kt` (`String`). The `groupByTo` with two lambdas already had it (P-885). No body changed; the calls go to the `Iterable` versions, which have `MutableMapLike`. `CharSequence` has no such function in the stdlib.
- Deviations: none from the ticket. `docs/dialect.md` states no old limit (line 587 already lists these functions with a linked map); `../gokotlinDocs` `reference/agents.mdx` line 253 does not state the limit either. Not touched.
- Golden: `tests/golden/linked_map_destination_arrays_strings/` with each of the five functions (`groupByTo` with one lambda, `associateTo`, `associateByTo`, `associateWithTo`, `toMap(destination)`) on an object array, an `IntArray` and a `String` (where the function exists), and with `linkedMapOf`, `mutableMapOf` and `HashMap`; `HashMap` and `mutableMapOf` are printed sorted. `.out` is the JVM run (`compare-jvm.sh`: SAME and SAME-PROD).
- Verification:
  - `compare-jvm.sh` on the probe (same file as the golden): normal SAME, `--prod` SAME-PROD; gofmt and go vet of the generated Go clean.
  - `goldenTest -Pcase=linked_map_destination_arrays_strings -PupdateGolden`, then `goldenTest` and `goldenProdTest` for it: pass.
  - Existing goldens that name these functions (10 by content: `group_by_to_values`, `hash_once_read_only`, `linked_map_operations`, `linked_map_order`, `list_reading_functions`, `map_of_lists`, `random_object_library`, `sequence_reading_functions`, `stdlib_gaps_genki2`, `value_class_over_nullable_collection_generic`), `goldenTest` and `goldenProdTest` each with `-Pcase`: all pass, their `.go` unchanged.
