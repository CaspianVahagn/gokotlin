// P-496: `withIndex()` of a sequence as a value, and lambdas that destructure their parameter and are not inlined
data class D(val a: Int, val b: String)
fun ap(f: (Pair<Int, Int>) -> Int): Int = f(1 to 2)
fun main() {
    println(sequenceOf(1 to 2).map { (a, b) -> a + b }.toList())
    val f: (Pair<Int, Int>) -> Int = { (a, b) -> a * b }
    println(f(3 to 4))
    println(ap { (a, b) -> a - b })
    println(ap { (_, b) -> b })
    println(ap { (_, _) -> 9 })
    val g: (D, D) -> String = { (a, b), (c, d) -> "$a$b$c$d" }
    println(g(D(1, "x"), D(2, "y"))); more(); en()
}
fun interface Op { fun go(p: Pair<Int, String>): String }
fun nest(): String {
    val f: (Pair<Int, Int>) -> (Pair<Int, Int>) -> Int = { (a, b) -> { (c, d) -> a * 1000 + b * 100 + c * 10 + d } }
    return "${f(1 to 2)(3 to 4)}"
}
fun late(xs: List<Pair<Int, String?>>): List<Int> { val fs = xs.map { (n, s) -> { m: Int -> n + m + (s?.length ?: -1) } }; return fs.map { it(10) } }
fun more() {
    println(Op { (n, s) -> s.repeat(n) }.go(2 to "ab"))
    println(nest())
    println(late(listOf(1 to "a", 2 to null)))
    println(sequenceOf("a", "b").withIndex().map { (i, x) -> x + i }.toList())
    println(sequenceOf(3, 4).withIndex().filter { (i, x) -> i + x > 3 }.map { it.value }.toList())
    val s = sequenceOf("p", "q").withIndex()
    for ((i, x) in s) println("$i $x")
    for (p in s) println(p)
    for (p in sequenceOf("p", "q").withIndex()) println("${p.index} ${p.value}")
    for ((i, x) in sequenceOf("p", "q").withIndex()) println("$i $x")
    for ((i, _) in emptySequence<Int>().withIndex()) println(i)
    val m = sequenceOf(1 to "x", 2 to "yy").associateByLen { (n, t) -> n + t.length }
    println(m)
    var calls = 0
    val g = generateSequence(1) { calls++; it * 2 }.withIndex()
    println(g.first { it.value > 5 }); println(calls)
    println(g.take(2).toList())
}
inline fun <T> Sequence<T>.associateByLen(crossinline f: (T) -> Int): List<Int> = map { f(it) }.toList()
fun en() {  println(listOf(5).withIndex().first()); val a: Any = listOf(5).withIndex().first(); println(a); val b = listOf("z").withIndex().first(); println("$b ${b.toString()}") }
