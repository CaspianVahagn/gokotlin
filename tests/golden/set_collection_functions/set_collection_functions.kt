// P-497: the collection functions on sets of plain keys, of key structs (a data class) and of hashed elements. The order of a set is random in Go (D14), so
// every result here is free of it.
data class Point(val x: Int, val y: Int)

data class Reading(val value: Double, val tags: List<Int>)

fun average(s: Set<Int>) = s.average()

fun names(s: Set<Point>) = s.map { it.x }.sorted()

fun heaviest(s: Set<Reading>) = s.maxBy { it.value }

fun main() {
    val s = setOf(3, 1, 2)
    println(s.fold(0) { a, x -> a + x })
    println(s.reduce { a, b -> a * b })
    println(s.sumOf { it * 2 })
    println("${s.min()} ${s.max()} ${s.minOf { -it }} ${s.maxBy { it % 3 }} ${s.minByOrNull { it }}")
    println(average(s))
    println(s.sortedBy { -it })
    println(s.sortedDescending())
    println(s.partition { it > 1 }.first.sorted())
    println(s.groupBy { it % 2 == 0 }.mapValues { it.value.sorted() })
    println(s.associateWith { it * it }.size)
    println(s.mapNotNull { if (it > 1) it else null }.sorted())
    println(s.flatMap { listOf(it, it * 10) }.sorted())
    println(s.chunked(2).map { it.size })
    println(s.windowed(2).size)
    println(s.zip(listOf(1, 2, 3)).size)
    println(s.withIndex().sumOf { it.index })
    println(s.mapIndexed { i, x -> i + x }.sum())
    println(s.containsAll(listOf(1, 2)))
    println(listOf(1, 2).containsAll(setOf(1, 4)))
    println(s.count { it > 1 })
    println(s.none { it > 3 })
    println(s.toIntArray().size)
    println(setOf(5).joinToString(prefix = "<", postfix = ">"))
    println(setOf(5).zip(1..3))
    println(setOf(5).withIndex().toList())
    println(setOf(5, 6).lastOrNull { it == 5 })
    println((s + 4).size)
    println((s - 2).sorted())
    println((listOf(9) + setOf(8)))
    val grown = mutableListOf(1)
    grown += setOf(2)
    println(grown)

    val points = setOf(Point(1, 2), Point(1, 2), Point(3, 4))
    println(names(points))
    println(points.maxBy { it.y })
    println(points.first { it.x == 3 })
    println(points.minWith(compareBy { it.y }))
    println(points.associateBy { it.x }.getValue(3))
    println((points union setOf(Point(9, 9))).size)

    val readings = setOf(Reading(1.5, listOf(1)), Reading(1.5, listOf(1)), Reading(2.5, listOf()))
    println(heaviest(readings))
    println(readings.sumOf { it.value })
    println(readings.any { it.tags.isEmpty() })
    println(readings.toList().size)
    println(setOf(2.5, 1.5).sorted())

    val maybe: Set<Int>? = if (s.size > 9) null else setOf(4)
    val absent: Set<Int>? = if (s.size > 9) setOf(4) else null
    println("${maybe?.first()} ${maybe?.map { it + 1 }} ${absent?.first()} ${absent.orEmpty().any()}")
    println(listOf(setOf(1), setOf(2, 1)).flatten().sorted())
}
