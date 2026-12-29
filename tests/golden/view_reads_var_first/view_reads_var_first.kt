// P-814: a view or a range as the receiver (or an argument) of an inlined function reads its `var` before the other arguments run, as in Kotlin
class Box(var s: Set<Int>, var m: Map<Int, Int>, var n: Int, var arr: IntArray)

fun views() {
    var s = setOf(1)
    println("set.withIndex " + s.withIndex().fold(run { s = setOf(9); 0 }) { a, (_, x) -> a + x })
    s = setOf(1)
    println("set.withIndex.withIndex " + s.withIndex().withIndex().fold(run { s = setOf(9); 0 }) { a, p -> a + p.value.value })
    var arr = intArrayOf(1, 2)
    println("arr.withIndex " + arr.withIndex().fold(run { arr = intArrayOf(9); 0 }) { a, (i, x) -> a + x * (i + 1) })
    var xs = listOf(1, 2)
    println("list.withIndex " + xs.withIndex().fold(run { xs = listOf(9); 0 }) { a, (_, x) -> a + x })
    var m = mapOf(1 to 2)
    println("values " + m.values.fold(run { m = mapOf(5 to 9); 0 }) { a, x -> a + x })
    m = mapOf(1 to 2)
    println("keys " + m.keys.fold(run { m = mapOf(5 to 9); 0 }) { a, x -> a + x })
    m = mapOf(1 to 2)
    println("entries " + m.entries.fold(run { m = mapOf(5 to 9); 0 }) { a, (k, v) -> a + k * 10 + v })
    m = mapOf(1 to 2)
    println("values.withIndex " + m.values.withIndex().fold(run { m = mapOf(5 to 9); 0 }) { a, (i, x) -> a + x + i })
    var linked = linkedMapOf(1 to 2, 3 to 4)
    println("linked.values " + linked.values.fold(run { linked = linkedMapOf(5 to 9); 0 }) { a, x -> a + x })
    // what is walked is the object, not a copy
    val live = mutableMapOf(1 to 2)
    println("live " + live.values.fold(run { live[5] = 6; 0 }) { a, x -> a + x })
}

fun ranges() {
    var n = 3
    println("1..n " + (1..n).fold(run { n = 9; 0 }) { a, x -> a + x })
    n = 3
    println("n..5 " + (n..5).fold(run { n = 1; 0 }) { a, x -> a + x })
    n = 3
    println("0..<n " + (0..<n).fold(run { n = 9; 0 }) { a, x -> a + x })
    n = 3
    println("downTo " + (n downTo 1).fold(run { n = 9; 0 }) { a, x -> a + x })
    n = 3
    println("step " + (1..n step 2).fold(run { n = 9; 0 }) { a, x -> a + x })
    n = 3
    println("reversed " + (1..n).reversed().fold(run { n = 9; 0 }) { a, x -> a * 10 + x })
    n = 3
    println("range.withIndex " + (1..n).withIndex().fold(run { n = 9; 0 }) { a, (i, x) -> a + x * i })
    var xs = listOf(1, 2)
    println("indices " + xs.indices.fold(run { xs = listOf(1, 2, 3, 4); 0 }) { a, x -> a + x + 1 })
    var c = 'c'
    println("char " + ('a'..c).fold(run { c = 'z'; "" }) { a, x -> a + x })
    // an operand changes the one before it
    n = 3
    println("n..next " + (n..run { n = 1; 5 }).fold(0) { a, x -> a + x })
    n = 3
    println("n++..n " + (n++..n).fold(n++) { a, x -> a + x })
}

fun functions() {
    var n = 3
    println((1..n).zip(run { n = 9; listOf(4, 5, 6, 7) }))
    n = 3
    println((1..n).joinToString(run { n = 1; "-" }))
    n = 3
    println((1..n).mapTo(run { n = 1; mutableListOf<Int>() }) { it })
    n = 3
    println((1..n).chunked(run { n = 9; 2 }))
    n = 3
    println((1..n).indexOf(run { n = 9; 5 }))
    var m = mapOf(1 to 2)
    println(m.values.joinToString(run { m = mapOf(3 to 4); "-" }))
    m = mapOf(1 to 2)
    println(m.values.contains(run { m = mapOf(3 to 4); 4 }))
}

fun properties() {
    val b = Box(setOf(1), mapOf(1 to 2), 3, intArrayOf(5))
    println("p set " + b.s.withIndex().fold(run { b.s = setOf(9); 0 }) { a, (_, x) -> a + x })
    println("p arr " + b.arr.withIndex().fold(run { b.arr = intArrayOf(9); 0 }) { a, (_, x) -> a + x })
    println("p values " + b.m.values.fold(run { b.m = mapOf(5 to 9); 0 }) { a, x -> a + x })
    println("p range " + (1..b.n).fold(run { b.n = 9; 0 }) { a, x -> a + x })
}

fun interface Change { fun run(): Int }

fun captured() {
    var s = setOf(1)
    var n = 3
    val change = { s = setOf(9); n = 9; 0 }
    println("lambda set " + s.withIndex().fold(change()) { a, (_, x) -> a + x })
    println("lambda range " + (1..n.coerceAtMost(3)).fold(change()) { a, x -> a + x })
    n = 3
    println("lambda bound " + (1..n).fold(change()) { a, x -> a + x })
    n = 3
    val o = object : Change { override fun run(): Int { n = 9; return 0 } }
    println("object " + (1..n).fold(o.run()) { a, x -> a + x })
    n = 3
    val inside = { (1..n).fold(run { n = 9; 0 }) { a, x -> a + x } }
    println("inside ${inside()} ${inside()}")
}

inline fun after(xs: Iterable<Int>, change: () -> Unit): Int {
    change()
    var t = 0
    for (x in xs) t += x
    return t
}

inline fun either(first: Boolean, xs: Iterable<Int>, change: () -> Unit): Int {
    if (first) change()
    return if (first) xs.sum() else xs.count()
}

fun ownInline() {
    var n = 3
    println(after(1..n) { n = 5 })
    var m = mapOf(1 to 2)
    println(after(m.values) { m = mapOf(3 to 4) })
    m = mapOf(1 to 2)
    println(either(true, m.values) { m = mapOf(3 to 4) })
}

// the change is in a branch that leaves the argument early
fun early(c: Boolean) {
    var n = 3
    println("return@run " + (1..n).fold(run { if (c) { n = 9; return@run 1 }; 0 }) { a, x -> a + x })
    n = 3
    println("throw " + (1..n).fold(try { if (c) { n = 9; throw IllegalStateException("x") }; 0 } catch (e: IllegalStateException) { 5 }) { a, x -> a + x })
    n = 3
    println("loop " + (1..n).fold(run { while (true) { if (c) { n = 9; break } }; 0 }) { a, x -> a + x })
    n = 3
    println("elvis " + (1..n).fold(listOf(1).firstOrNull { n = 9; it > 1 } ?: 7) { a, x -> a + x })
}

fun smart(given: Set<Int>?) {
    var q = given
    if (q != null) println("smart " + q.withIndex().fold(run { q = null; 0 }) { a, (_, x) -> a + x })
}

fun main() {
    views()
    ranges()
    functions()
    properties()
    captured()
    ownInline()
    early(true)
    smart(setOf(1))
}
