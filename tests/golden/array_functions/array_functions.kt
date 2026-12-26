// P-503: the functions of `IntArray` and the other arrays; the output is that of JVM Kotlin.
fun log(a: IntArray): IntArray { print("eval "); return a }

fun findIt(a: IntArray): Int { a.forEach { if (it > 1) return it }; return -1 }

fun arrays() {
    println(arrayOf(3, 1, 2).sortedArray().toList())
    println(arrayOf(1, 2, 3).withIndex().count())
    println((arrayOf(1, 2) + 3).toList())
    println(arrayOf(1, 2, 3).sliceArray(0..1).toList())
    println(arrayOf(1, 2, 3).first { it > 1 })
    println(arrayOf(1, 2, 3).fold(0) { a, x -> a + x })
    println(intArrayOf(3, 1, 2).sortedArray().toList())
    println(intArrayOf(3, 1, 2).sortedDescending())
    println(intArrayOf(3, 1, 2).map { it + 1 })
    println(intArrayOf(3, 1, 2).filter { it > 1 })
    println(intArrayOf(3, 1, 2).maxOrNull())
    println(intArrayOf(3, 1, 2).average())
    println(intArrayOf(3, 1, 2).indexOf(1))
    println(intArrayOf(3, 1, 2).sumOf { it * 2 })
    println(intArrayOf(3, 1, 2).reversed())
    println(intArrayOf(3, 1, 2).reversedArray().toList())
    println(intArrayOf(3, 1, 2).fold(0) { a, x -> a + x })
    println(intArrayOf(3, 1, 2).reduce { a, x -> a + x })
    println(intArrayOf(3, 1, 2).toSet().size)
    println(intArrayOf(3, 1, 2).withIndex().count())
    println(intArrayOf(3, 1, 2).zip(intArrayOf(1, 2, 3)))
    println(intArrayOf(3, 1, 2).binarySearch(1) >= 0)
    println((intArrayOf(1) + 2).toList())
    println((intArrayOf(1) + intArrayOf(2) + listOf(3)).toList())
    println(intArrayOf(3, 1, 2).getOrNull(9))
    println(intArrayOf(3, 1, 2).firstOrNull { it > 5 })
    println(intArrayOf(3, 1, 2).minOrNull())
    println(intArrayOf(3, 1, 2).mapIndexed { i, x -> i * x })
    println(intArrayOf(3, 1, 2).groupBy { it % 2 }.size)
    println(intArrayOf(3, 1, 2).toTypedArray().size)
    println(doubleArrayOf(1.5, 2.5).average())
    println(arrayOf(1, 2).toString().length > 3)
    println(arrayOf("b", "a").sortedArray().toList())
    println(arrayOf(arrayOf(1), arrayOf(2)).flatten())
    println(doubleArrayOf(2.0, Double.NaN, 1.0).sortedArray().toList())
    println(doubleArrayOf(2.0, 1.0).sortedArrayDescending().toList())
    println(longArrayOf(2L, 1L).sum() + byteArrayOf(1, 2).sum() + floatArrayOf(1f).sum().toInt() + arrayOf(1, 2).sum())
    println(log(intArrayOf(5, 6)).map { it }.filter { it > 5 })
    println(findIt(intArrayOf(1, 2, 3)))
    println(intArrayOf(1, 2, 3).map { it * 2 }.filter { it > 2 }.sum())
    println(arrayOf("a", null, "b").filterNotNull())
    println(arrayOf("a", null).map { it })
    val src = intArrayOf(1, 2, 3)
    src.forEach { if (it == 1) src[2] = 9; print(it) }
    println()
    println(charArrayOf('a', 'b').joinToString("-"))
    println(booleanArrayOf(true, false).count { it })
    println(intArrayOf(1, 2, 3).take(2) + intArrayOf(1, 2, 3).drop(2) + intArrayOf(4).first())
}

fun empties() {
    val e = intArrayOf()
    println(listOf<Any?>(e.map { it }, e.maxOrNull(), e.sum(), e.average(), e.reversedArray().size, e.sortedArray().size))
    try { println(e.first()) } catch (x: NoSuchElementException) { println("none") }
    try { println(e.max()) } catch (x: NoSuchElementException) { println("none") }
    try { println(e.reduce { a, b -> a + b }) } catch (x: UnsupportedOperationException) { println("empty reduce") }
}

fun main() { arrays(); empties() }
