@file:OptIn(ExperimentalStdlibApi::class)

// P-652: `isSorted*` / `allEqual*` of `Iterable` and `Sequence`. The output is that of JVM Kotlin.


data class P(val a: Int, val b: String)

var calls = 0
fun key(p: P): Int { calls++; return p.a }

fun seq(vararg xs: Int): Sequence<Int> = sequence { for (x in xs) yield(x) }

fun lists(l: List<Int>) {
    println("${l.isSorted()} ${l.isSortedDescending()} ${l.allEqual()}")
    println("${l.isSortedBy { -it }} ${l.isSortedByDescending { -it }} ${l.allEqualBy { it % 2 }}")
    println(l.isSortedWith(compareByDescending { it }))
}

fun sequences(s: Sequence<Int>) {
    println("${s.isSorted()} ${s.isSortedDescending()} ${s.allEqual()}")
    println("${s.isSortedBy { -it }} ${s.isSortedByDescending { -it }} ${s.allEqualBy { it % 2 }}")
    println(s.isSortedWith(compareByDescending { it }))
}

fun <T : Comparable<T>> generic(i: Iterable<T>) = i.isSorted()

fun main() {
    for (l in listOf(listOf<Int>(), listOf(1), listOf(1, 2, 2), listOf(3, 1), listOf(2, 2, 2), listOf(1, 3, 2))) {
        lists(l)
        sequences(l.asSequence())
    }
    sequences(seq(5, 7, 9))
    val ps = listOf(P(1, "a"))
    println("${ps.isSortedBy(::key)} ${ps.allEqualBy(::key)} $calls")
    val more = listOf(P(1, "a"), P(1, "b"), P(2, "a"))
    println("${more.isSortedBy(::key)} ${more.asSequence().isSortedByDescending(::key)} ${more.allEqualBy(::key)} $calls")
    println("${more.allEqual()} ${listOf(P(1, "a"), P(1, "a")).allEqual()}")
    println(listOf<Int?>(null, 1, 2).isSortedBy { it })
    println(listOf<Int?>(1, null).isSortedByDescending { it })
    println(listOf<Int?>(null, null).allEqual())
    val d = listOf(Double.NaN, Double.NaN)
    println("${d.allEqual()} ${d.asSequence().allEqual()} ${listOf(0.0, -0.0).allEqual()} ${listOf(1.0f, 1.0f).allEqual()}")
    println("${listOf(1.0, Double.NaN).isSorted()} ${listOf(-0.0, 0.0).isSorted()} ${listOf(0.0, -0.0).isSorted()} ${sequenceOf(Double.NaN, 1.0).isSortedDescending()}")
    println("${generic(linkedSetOf("a", "b"))} ${(1..5).isSorted()} ${(5 downTo 1).isSortedDescending()} ${"ab".asIterable().isSorted()}")
    println("${arrayOf(1, 1).allEqual()} ${intArrayOf(1, 2).allEqualBy { it > 0 }} ${doubleArrayOf(Double.NaN, Double.NaN).allEqual()}")
}
