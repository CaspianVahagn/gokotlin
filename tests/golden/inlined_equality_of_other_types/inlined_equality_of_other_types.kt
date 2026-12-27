// P-663: `a == b` of an inlined body whose operands are values of different types: false, and both operands run
inline fun <T> eq(a: T, b: T) = a == b
inline fun <T> ne(a: T, b: T) = a != b
inline fun <T> at(xs: List<T>, v: T): Int { for (i in xs.indices) if (xs[i] == v) return i; return -1 }
var n = 0
fun <T> say(x: T): T { n++; return x }
fun main() {
    println("${eq<Any>(1.0, 1)} ${eq<Any>(1, 1L)} ${eq<Any>("a", 'a')} ${eq<Any>(1f, 1.0)} ${eq<Any>(true, 1)} ${ne<Any>(1.0, 1)}")
    val d = 1.0; val i = 1; val l = 1L; val s = "a"
    println("${eq<Any>(d, i)} ${eq<Any>(i, l)} ${eq<Any>(s, i)} ${ne<Any>(i, s)} ${eq<Any>(say(d), say(i))} $n")
    val di: Double? = null; val ii: Int? = null; val i1: Int? = 1
    println("${eq<Any?>(di, ii)} ${eq<Any?>(di, i1)} ${eq<Any?>(d, ii)} ${eq<Any?>(i, i1)} ${ne<Any?>(di, ii)} ${eq<Any?>(null, ii)}")
    if (eq<Any>(d, i)) println("no") else println("yes")
    println(at<Any>(listOf(1, 1.0, "a"), 1.0))
    println("${eq<Any>(listOf(1), "a")} ${eq<Any>(d, listOf(1))} ${eq<Number>(1, 1.0)} ${eq<Comparable<*>>("1", 1)}")
}
