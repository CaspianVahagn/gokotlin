class Count(val n: Int) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = object : Iterator<Int> {
        var i = 0
        override fun hasNext(): Boolean = i < n
        override fun next(): Int { println("next ${i + 1}"); return ++i }
    }
}

data class P(val name: String, val age: Int)

fun kind(e: Exception): String = when (e) {
    is NoSuchElementException -> "NoSuch"
    is UnsupportedOperationException -> "Unsupported"
    is IndexOutOfBoundsException -> "Index"
    is IllegalStateException -> "State"
    is IllegalArgumentException -> "Argument"
    else -> "other"
}

fun attempt(f: () -> Any?) {
    try { println(f()) } catch (e: Exception) { println(kind(e) + ": " + e.message) }
}

fun firstBig(xs: List<Int>): Int {
    xs.foldIndexed(0) { i, a, x -> if (x > 2) return i; a }
    xs.zipWithNext { a, b -> if (b > a) return a; 0 }
    return -1
}

fun seqReturn(): Int {
    sequenceOf(1, 2, 3).groupBy { if (it == 2) return 20; it }
    return 0
}

fun main() {
    val xs = listOf(3, 1, 4, 1, 5, 9, 2, 6)
    val empty = emptyList<Int>()
    val set = setOf(7)
    val m = mapOf("a" to 1)
    println(xs.joinToString(limit = 0))
    println(xs.joinToString(limit = 3, truncated = "etc"))
    println(xs.joinToString(limit = 100))
    println(xs.joinToString("/", "[", "]", 1) { "<$it>" })
    println(set.joinToString(limit = 0, prefix = "{", postfix = "}"))
    println(m.keys.joinToString(limit = 1))
    println((1..6).joinToString(limit = 2))
    println((1..3).joinTo(StringBuilder("r:"), ";").toString())
    println(listOf(1, 2, 3).windowed(2, 5))
    println(listOf(1, 2, 3, 4, 5).windowed(3, 2, true))
    println(listOf(1, 2, 3, 4, 5).windowed(3, 2, false))
    println(empty.windowed(3, 2, true))
    println((1..5).windowed(2))
    println((1..5).windowed(2, 2, true))
    println((1..5).chunked(2) { it.joinToString("-") })
    println(set.chunked(2) { it.size })
    attempt { xs.windowed(0, 1) }
    attempt { xs.windowed(1, 0) }
    attempt { xs.chunked(0) { it.size } }
    println(listOf(1, 2, 3).foldRight("") { x, acc -> acc + x })
    println(listOf("a", "b", "c").reduceRight { x, acc -> x + acc })
    println(listOf("a", "b", "c").foldRightIndexed("") { i, x, acc -> "$acc$i$x" })
    attempt { empty.reduceRight { x, a -> x + a } }
    attempt { empty.reduceIndexed { _, a, x -> x + a } }
    println(empty.reduceRightOrNull { x, a -> x + a })
    println(empty.runningReduce { a, x -> a + x })
    println(empty.scan(5) { a, x -> a + x })
    println((1..4).runningFoldIndexed(0) { i, a, x -> a + i * x })
    println(set.scanIndexed(1) { i, a, x -> a + i + x })
    println(empty.singleOrNull())
    println(set.singleOrNull())
    println(xs.singleOrNull { it == 9 })
    println(xs.singleOrNull { it == 1 })
    println((1..1).singleOrNull())
    attempt { empty.firstNotNullOf { it } }
    println((1..5).firstNotNullOfOrNull { if (it > 2) "v$it" else null })
    println(empty.elementAtOrElse(0) { it + 10 })
    println((5..8).elementAtOrNull(2))
    println(set.elementAtOrElse(-1) { 0 })
    attempt { (5..8).elementAt(9) }
    println(xs.indexOfLast { it == 1 })
    println(empty.indexOfLast { it == 1 })
    println((1..9).indexOfLast { it % 2 == 0 })
    println(xs.takeLastWhile { it != 5 })
    println(xs.dropLastWhile { it != 5 })
    println(xs.takeLastWhile { true }.size)
    println(xs.slice(2..4))
    println(xs.slice(3..2))
    attempt { xs.slice(6..9) }
    println(xs.asReversed())
    println((1..9).dropWhile { it < 7 })
    println(listOf(1.toByte(), 127.toByte()).sum())
    println(setOf(1.toShort(), 30000.toShort()).sum() + 40000)
    println(listOf(1.5f, 2.25f).sum())
    println(empty.map { it.toFloat() }.sum())
    println(listOf<Short>(1, 2).average())
    println(listOf<Byte>().average())
    println((1u..3u).sum())
    println(listOf(1uL, 2uL).sum())
    println(listOf(1, 2).sumOf { it.toULong() })
    println((1..4).sumOf { it.toUInt() })
    println(xs.binarySearch(100))
    val sorted = listOf(1, 3, 3, 3, 7, 9)
    println(sorted.binarySearch(3))
    println(sorted.binarySearch(0))
    println(sorted.binarySearch(8))
    println(sorted.binarySearch(8, 0, 2))
    println(sorted.binarySearch { it - 7 })
    println(listOf(1.0, 2.0, Double.NaN).binarySearch(Double.NaN))
    println(listOf(null, 1, 2).binarySearch(null))
    println(listOf("b", "a").binarySearch("a", reverseOrder()))
    println(listOf(P("a", 1), P("b", 5)).binarySearchBy(5) { it.age })
    println(empty.binarySearch(1))
    attempt { sorted.binarySearch(1, 3, 2) }
    attempt { sorted.binarySearch(1, -1, 2) }
    attempt { sorted.binarySearch(1, 0, 7) }
    val own = Count(4)
    println(own.take(0))
    println(own.elementAtOrNull(1))
    println(own.singleOrNull())
    println(own.firstNotNullOfOrNull { if (it > 1) it else null })
    println(own.joinToString(limit = 1))
    println(own.zipWithNext())
    println(listOf(1, 2, 3).iterator().next())
    val it2 = xs.listIterator()
    println("${it2.next()} ${it2.next()} ${it2.previous()} ${it2.nextIndex()} ${it2.previousIndex()} ${it2.hasPrevious()}")
    attempt { xs.listIterator().previous() }
    attempt { xs.listIterator(20) }
    val li = xs.listIterator(6)
    for (x in li) print("$x ")
    println()
    println(firstBig(xs))
    println(seqReturn())
    attempt { listOf(1, null).requireNoNulls() }
    println(listOf(1, 2).requireNoNulls())
    println(listOfNotNull("a", null, "b"))
    println(listOfNotNull<String>())
    println(listOfNotNull(null as String?))
    println(listOfNotNull("x"))
    val nothing: List<Int>? = null
    println(nothing.isNullOrEmpty())
    val some: List<Int>? = xs
    if (!some.isNullOrEmpty()) println(some.size)
    println((null as Map<Int, Int>?).isNullOrEmpty())
    println(m.isNullOrEmpty())
    println(set.asIterable().map { it + 1 })
    val words = listOf("apple", "banana", "avocado", "cherry", "blueberry")
    println(words.groupingBy { it.first() }.eachCount().entries.map { "${it.key}${it.value}" }.sorted())
    println(words.groupingBy { it.first() }.fold(0) { a, w -> a + w.length }.entries.map { "${it.key}${it.value}" }.sorted())
    println(words.groupingBy { it.first() }.reduce { _, a, w -> "$a+$w" }.values.sorted())
    println(words.groupingBy { it.length }.aggregate { k, acc: String?, e, first -> if (first) "$k:$e" else "$acc,$e" }.values.sorted())
    println(words.groupingBy { it.first() }.fold({ k, _ -> k.toString() }) { _, a, w -> a + w.length }.values.sorted())
    println(setOf("x").groupingBy { it }.eachCount())
    println((1..5).groupingBy { it % 2 == 0 }.eachCount()[true])
    println(words.groupBy({ it.first() }, { it.length })['a'])
    println(words.associateBy({ it.first() }, { it.length })['b'])
    println(words.distinctBy { it.first() })
    println(words.groupByTo(mutableMapOf<Char, MutableList<String>>()) { it.first() }['b'])
    println(words.associateWithTo(mutableMapOf<String, Int>()) { it.length }["apple"])
    println((1..3).mapTo(mutableSetOf<Int>()) { it % 2 }.sorted())
    println((1..6).filterTo(mutableListOf<Int>()) { it % 2 == 0 })
    println(set.filterNotTo(mutableListOf<Int>()) { it > 1 })
    println(listOf(1, null, 2).filterNotNullTo(mutableListOf<Int>()))
    println(words.flatMapTo(mutableListOf<Char>()) { listOf(it.first()) })
    println(listOf(1, 2).flatMap { setOf(it, it) })
    val iterables: List<Iterable<Int>> = listOf(Count(2))
    println(iterables.flatMap { it })
    println(listOf(1, 2).flatMapIndexed { i, x -> setOf(i, x) }.sorted())
    println(listOf("a" to 1, "a" to 2).toMap())
    println(listOf("a" to 1).toMap(mutableMapOf<String, Int>()))
    println(listOf(P("a", 1), P("a", 1), P("b", 1)).distinctBy { it })
    println(xs.onEachIndexed { i, x -> if (i == 0) print("first=$x ") }.size)
    println(listOf("a", "bb").minOfOrNull { it.length.toDouble() })
    println(empty.minOfOrNull { it })
    println(Double.NaN.equals(Double.NaN))
    println(0.0.equals(-0.0))
    println(1.5f.equals(1.5f))
    println(xs.getOrElse(-1) { -it })
    val arr = arrayOf(1, 2, 3)
    println(arr.getOrNull(5))
    println(doubleArrayOf(1.5).getOrNull(0))
    // arrays (no zipWithNext of an array on the JVM: an addition of gokotlin)
    println(arr.getOrNull(1))
    println(arr.zipWithNext())
    println(intArrayOf(4, 7, 9).zipWithNext { a, b -> b - a })
    println(charArrayOf('a').zipWithNext())
}
