// P-673: `xs?.indices` of a list, array or string that may be null: the null test is the receiver's, no range is a Go value
fun source(name: String, xs: List<Int>?): List<Int>? {
    println("source $name")
    return xs
}

fun n(i: Int): Int {
    println("n$i")
    return i
}

fun texts(xs: List<Int>?, a: IntArray?, s: String?) {
    println(xs?.indices)
    println("a ${a?.indices} s ${s?.indices}")
    println("" + xs?.indices + "/" + s?.indices.toString())
    println(xs?.indices?.reversed())
    println("${source("t", xs)?.indices} ${source("u", null)?.indices}")
}

fun safeCalls(xs: List<Int>?, a: Array<String>?, s: String?) {
    xs?.indices?.forEach { println("x$it") }
    a?.indices?.forEach { i ->
        if (i == 1) return@forEach
        println(a[i])
    }
    s?.indices?.reversed()?.forEach { print(s[it]) } ?: print("no text")
    println()
    println(xs?.indices?.last)
    println(xs?.indices?.last ?: -7)
    println(xs?.indices?.map { it * 2 })
    println(xs?.indices?.contains(1))
    println(xs?.indices?.fold(n(7)) { x, y -> x * 2 + y })
}

fun sum(xs: List<Int>?): Int {
    var sum = 0
    for (i in xs?.indices ?: return -1) sum += xs[i]
    for (i in xs?.indices?.reversed() ?: throw IllegalStateException()) sum = sum * 10 + i
    return sum
}

fun loops(a: IntArray?, s: String?) {
    for (i in a?.indices ?: return println("no array")) println(a[i])
    for (i in s?.indices ?: return println("no string")) println(s[i])
    for (i in (s ?: return).indices.reversed()) print(s[i])
    println()
}

fun jumps(lists: List<List<Int>?>) {
    outer@ for (xs in lists) {
        for (i in xs?.indices ?: continue@outer) {
            if (i == 2) break
            print(i)
        }
        println()
    }
    for (xs in lists) for (i in source("jump", xs)?.indices ?: break) println(i)
}

fun values(xs: List<Int>?, k: Int) {
    val r = xs?.indices ?: return println("no range")
    println("$r ${r.last} ${k in r} ${r.map { it + 1 }}")
    println(if (k in (xs?.indices ?: return)) "in" else "out")
}

/** The size is read once, where Kotlin reads it. */
class Box(var xs: MutableList<Int>?) {
    var reads = 0
    val list: MutableList<Int>?
        get() {
            reads++
            return xs
        }

    fun grow() {
        list?.indices?.forEach { list?.add(it) }
        for (i in list?.indices ?: return println("empty box $reads")) xs?.add(i)
        println("$xs $reads")
        println("${xs?.indices} ${xs?.add(1)} ${xs?.indices}")
    }
}

inline fun each(xs: List<Int>?, f: (Int) -> Unit) {
    for (i in xs?.indices ?: return) f(i)
}

fun <T> count(xs: List<T>?): Int {
    try {
        for (i in xs?.indices ?: return -1) if (i == 1) return i
        return 0
    } finally {
        println("finally")
    }
}

fun main() {
    val xs = listOf(5, 6, 7)
    texts(xs, intArrayOf(1), "abcd")
    texts(null, null, null)
    texts(emptyList(), IntArray(0), "")
    safeCalls(xs, arrayOf("p", "q", "r"), "xyz")
    safeCalls(null, null, null)
    println(sum(xs))
    println(sum(null))
    loops(intArrayOf(9, 8), "uv")
    loops(null, "uv")
    loops(IntArray(0), null)
    jumps(listOf(xs, null, listOf(1), emptyList()))
    values(xs, 2)
    values(null, 2)
    Box(mutableListOf(1, 2)).grow()
    Box(null).grow()
    each(xs) { print(it) }
    each(null) { print(it) }
    println()
    println(count(xs))
    println(count<Int>(null))
}
