data class P(val n: Int)

fun kind(e: Exception): String = when (e) {
    is NoSuchElementException -> "NoSuch"
    is UnsupportedOperationException -> "Unsupported"
    is IndexOutOfBoundsException -> "Index"
    is IllegalArgumentException -> "Argument"
    else -> "other"
}

fun attempt(f: () -> Any?) {
    try { println(f()) } catch (e: Exception) { println(kind(e) + ": " + e.message) }
}

fun early(): Int {
    sequenceOf(1, 2, 3).associateWith { if (it == 2) return 20; it }
    return 0
}

fun src(): Sequence<Int> = generateSequence(1) { it + 1 }.onEach { println("gen $it") }

fun main() {
    val s = sequenceOf(3, 1, 4, 1, 5)
    val e = emptySequence<Int>()
    println(s.plus(3).toList())
    println((s + listOf(1, 2)).toList())
    println((s + setOf(7)).toList())
    println((s + sequenceOf(9)).toList())
    println(s.plusElement(0).toList())
    println((s - 1).toList())
    println(s.windowed(2).toList())
    println(s.windowed(3, 2, true).toList())
    println(s.windowed(2, 4).toList())
    println(s.windowed(2, 1) { it.sum() }.toList())
    println(s.chunked(2) { it.joinToString("-") }.toList())
    println(s.zipWithNext().toList())
    println(s.zipWithNext { a, b -> b - a }.toList())
    println(e.zipWithNext().toList())
    println(s.flatMap { listOf(it, it) }.toList())
    println(s.flatMap { setOf(it) }.toList())
    println(s.flatMap { sequenceOf(it, -it) }.toList())
    println(s.scan(0) { a, x -> a + x }.toList())
    println(s.runningReduce { a, x -> a + x }.toList())
    println(e.runningFold(5) { a, x -> a + x }.toList())
    println(s.distinctBy { it % 3 }.toList())
    println(s.filterIndexed { i, _ -> i % 2 == 0 }.toList())
    println(s.mapIndexedNotNull { i, x -> if (i > 0) x else null }.toList())
    println(sequenceOf<Any>(1, "a").filterIsInstance<String>().toList())
    println(s.onEachIndexed { i, x -> print("$i:$x ") }.count())
    println()
    println(s.sortedByDescending { it }.toList())
    println(src().take(2).windowed(2).toList())
    println(src().elementAtOrElse(2) { -1 })
    println(src().firstNotNullOf { if (it > 2) "v$it" else null })
    println(src().indexOfFirst { it == 3 })
    println(src().take(3).singleOrNull())
    println(s.groupBy { it % 2 })
    println(s.groupBy({ it % 2 }, { "v$it" }))
    println(s.associate { it to -it }.keys.sorted())
    println(s.associateBy { it % 3 }.values.sorted())
    println(s.associateWith { it * 2 }.size)
    println(s.partition { it > 2 })
    println(s.map { it to "x" }.toMap().keys.sorted())
    println(s.map { it to "x" }.unzip().first)
    println(s.maxBy { it })
    println(s.minByOrNull { -it })
    println(s.maxOf { it * 2 })
    println(s.minOfOrNull { it.toDouble() })
    println(e.maxByOrNull { it })
    attempt { e.maxOf { it } }
    println(s.findLast { it < 4 })
    println(s.last { it < 4 })
    attempt { e.last { true } }
    println(s.lastOrNull { it > 9 })
    attempt { e.single() }
    attempt { s.single() }
    attempt { s.single { it == 1 } }
    println(s.single { it == 4 })
    println(e.singleOrNull())
    println(sequenceOf(1).singleOrNull())
    println(s.indexOf(1))
    println(s.lastIndexOf(1))
    println(s.indexOfLast { it == 3 })
    println(s.foldIndexed("") { i, a, x -> "$a$i:$x;" })
    println(s.reduceOrNull { a, x -> a * x })
    println(e.reduceOrNull { a, x -> a * x })
    println(sequenceOf(1.toByte(), 2.toByte()).sum())
    println(sequenceOf(1.5f, 2.5f).sum())
    println(sequenceOf(1L, 2L).average())
    println(sequenceOf(1u, 2u).sum())
    println(s.sumOf { it.toUInt() })
    println(s.toMutableSet().sorted())
    println(s.toHashSet().size)
    println(s.toCollection(mutableListOf(0)))
    println(s.mapTo(mutableListOf<String>()) { "m$it" })
    println(s.filterTo(mutableSetOf<Int>()) { it > 1 }.sorted())
    println(s.filterNotTo(mutableListOf<Int>()) { it > 1 })
    println(s.joinTo(StringBuilder("j="), "|").toString())
    println(s.joinToString(limit = 2))
    println(s.joinToString("+", limit = 1) { "n$it" })
    println(s.groupingBy { it % 2 }.eachCount())
    println(early())
    println(s.map { P(it) }.associateBy { it }.size)
    println(s.requireSizes())
    println(listOf(1.0, 2.0, Double.NaN).binarySearch(Double.NaN))
}

fun Sequence<Int>.requireSizes(): Int = count()
