import go.maps.collect as collectMap
import go.maps.keys
import go.slices.all
import go.slices.collect
import go.slices.sorted
import go.slices.values

// P-80: a Go iterator (`iter.Seq[V]`) is a Kotlin `Sequence<V>` (the same Go type, ADR-0023), `iter.Seq2[K, V]` is a `Sequence<Pair<K, V>>`.
fun main() {
    // Seq, Go to Kotlin: a for loop, the early end, Kotlin operators on it
    for (x in values(listOf(1, 2, 3))) println(x)
    for (x in values(listOf(10, 20, 30))) {
        if (x == 20) break
        println(x)
    }
    println(values(listOf(1, 2, 3, 4)).filter { it % 2 == 0 }.toList())

    // Seq, Kotlin to Go: a Kotlin sequence is passed on to slices.Collect / slices.Sorted
    println(collect(sequenceOf(1, 2, 3).map { it * it }))
    println(sorted(sequenceOf(3, 1, 2)))
    println(collect(values(listOf("a", "b"))))

    // Seq2: pairs
    for ((i, v) in all(listOf("a", "b"))) println("$i=$v")
    val pairs = all(listOf("x", "y", "z")).toList()
    println(pairs.size)
    println(pairs[2].first)
    println(pairs[2].second)

    // Seq2, Kotlin to Go: maps.Collect takes the pairs
    val m = collectMap(sequenceOf(Pair("one", 1), Pair("two", 2)))
    println(m["two"])
    println(sorted(keys(m)))
}
