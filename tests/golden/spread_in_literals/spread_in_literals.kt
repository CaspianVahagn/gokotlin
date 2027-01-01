// P-871: a spread in the literal of a list, a set or a sequence: the parts in order, a copy of the array, converted where the element type is wider
interface Shape
data class Sq(val s: Int) : Shape
data class K(val a: Int, val b: String)
enum class C { R, G }
fun e(s: String): String { println("e $s"); return s }
fun arr(vararg s: String): Array<String> { println("arr ${s.size}"); return arrayOf(*s) }
inline fun <T> il(vararg xs: T): List<T> = listOf(*xs)
inline fun <T> ils(vararg xs: T): Set<T> = mutableSetOf(*xs)
fun <T> gl(vararg xs: T): List<T> = listOf(*xs)
fun <T> gm(vararg xs: T): MutableList<T> = mutableListOf(*xs)
fun <T> gs(vararg xs: T): Set<T> = setOf(*xs)
fun <T> first(xs: List<T>) = xs.first()
fun opt(xs: List<String> = listOf(*arrayOf("d"))) = xs
class H(vararg xs: Int?) { val l = listOf(*xs) ; val s = sequenceOf(0, *xs, 9) }
fun main() {
    fromVararg("x", "y", "x")
    println(listOf(e("1"), *arr("2", "3"), e("4"), *arr("5"), e("6")))
    println(setOf(e("1"), *arr("2", "3"), e("4"), *arr("5"), e("1")).sorted())
    println(mutableListOf(*arr()).size)
    println(listOf<String>(*arr()) == emptyList<String>())
    val a = arrayOf(1, 2, 3)
    val l = listOf(*a); val ml = mutableListOf(*a); val sq = sequenceOf(*a); val al = arrayListOf(*a, 4)
    a[0] = 100; ml.add(7); al.add(8)
    println("$l $ml ${sq.toList()} $al ${a.toList()}")
    val sqs = arrayOf(Sq(1), Sq(2))
    val w: List<Shape> = listOf(*sqs); println(w)
    val w2 = listOf<Shape>(Sq(0), *sqs); println(w2)
    val w3 = mutableListOf<Any>("a", *a, *sqs); println(w3)
    val w4: Set<Shape> = setOf(*sqs); println(w4.size); val w5 = setOf<Shape>(Sq(7), *sqs); println(w5.size)
    val n = arrayOf(1, null, 2); println(listOf(*n)); println(listOf(0, *n).filterNotNull().sum()); println(mutableListOf<Int?>(*a))
    println(listOfNotNull(*n)); println(setOfNotNull(1, *n).size)
    val ks = arrayOf(K(1, "a"), K(1, "a"), K(2, "b"))
    println(setOf(*ks).size); println(mutableSetOf(K(9, "z"), *ks).size); println(K(2, "b") in hashSetOf(*ks)); println(linkedSetOf(*ks))
    val ls = arrayOf(listOf(1), listOf(1), listOf(2)); println(setOf(*ls)); println(linkedSetOf(listOf(2), *ls))
    println(setOf(C.R, *arrayOf(C.G, C.R)).size)
    println("${il("a", "b")} ${ils(1, 1).size} ${gl(1, 2)} ${gm("x").also { it.add("y") }} ${gs(1, 1, 2).size}")
    for (x in listOf(*a)) print("$x "); println()
    println(listOf(*a).map { it + 1 }.filter { it > 3 }); println(2 in setOf(*a)); println(listOf(*a).sumOf { it })
    println(first(listOf(*arr("q")))); println(opt())
    val h = H(1, null, 3); println("${h.l} ${h.s.toList()} ${h.s.count()}")
    println(listOf(*Array(3) { it * 2 })); println(listOf(*"a,b".split(",").toTypedArray()))
    println(listOf(*a) == listOf(100, 2, 3)); println(listOf(listOf(*a), listOf(*a)).size)
    println(if (a.size > 2) listOf(*a) else listOf()); println("${setOf(*a).size}${listOf(*a)}")
    println("a-b_c".split(*arrayOf("-", "_"))); println("xxaxy".trim(*charArrayOf('x', 'y'))); println("a-b_c".split(*charArrayOf('-', '_')))
    println("a-b_c".split("-", *arrayOf("_"), limit = 2)); println("xxaxy".trimEnd('x', *charArrayOf('y')))
}
fun fromVararg(vararg xs: String) {
    println(listOf(*xs)); println(mutableListOf(*xs)); println(setOf(*xs).sorted()); println(arrayListOf(*xs)); println(hashSetOf(*xs).sorted())
    println(linkedSetOf(*xs)); println(listOfNotNull(*xs)); println(listOf("a", *xs, "b")); println(mutableListOf("a", *xs)); println(setOf("a", *xs).sorted())
    println(arrayOf("a", *xs).size); println(sequenceOf(*xs).toList())
}

