// P-776: a cast to a supertype that the types decide is the conversion of a variable of that type, the operand evaluated once
class It(val n: Int) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = listOf(n).iterator()
}
class Src : Iterator<Int> {
    var i = 0
    override fun hasNext() = i < 2
    override fun next() = ++i
}
class Desc : Comparator<Int> {
    override fun compare(a: Int, b: Int) = b - a
}
open class Animal(val name: String)
class Dog(name: String) : Animal(name)
interface Named
class N : Named
var evals = 0
fun xs(): List<Int> { evals++; return listOf(3, 1, 2) }
fun maybe(b: Boolean): List<Int>? = if (b) listOf(1) else null
fun sum(i: Iterable<Int>): Int { var s = 0; for (x in i) s += x; return s }
fun main() {
    val a = listOf(1) as Iterable<Int>
    println(sum(a))
    println(sum(xs() as Iterable<Int>))
    println(evals)
    val q = listOf(1) as? Iterable<Int>
    println(q?.let { sum(it) })
    val n = maybe(false) as Iterable<Int>?
    println(n)
    val m = maybe(true) as Iterable<Int>?
    println(m?.let { sum(it) })
    val o = maybe(false) as? Iterable<Int>
    println(o)
    val o2 = maybe(true) as? Iterable<Int>
    println(o2?.count())
    try { val z = maybe(false) as Iterable<Int>; println(sum(z)) } catch (e: NullPointerException) { println("NPE") }
    val c = listOf(1, 2) as Collection<Int>
    println(c.size)
    val s = setOf(1, 2) as Iterable<Int>
    println(sum(s))
    val ml = mutableListOf(1, 2) as List<Int>
    println(ml)
    val mi = mutableListOf(1, 2) as Iterable<Int>
    println(sum(mi))
    val mc = mutableSetOf(1) as Set<Int>
    println(mc)
    val it1 = Src() as Iterator<Int>
    println(it1.next() + it1.next())
    val iv = It(5) as Iterable<Int>
    println(sum(iv))
    val d = Desc() as Comparator<Int>
    println(listOf(1, 3, 2).sortedWith(d))
    println(listOf(1, 3, 2).sortedWith(compareBy<Int> { it } as Comparator<Int>))
    val an = Dog("rex") as Animal
    println(an.name)
    val nm = N() as Named
    println(nm is Named)
    val an2 = listOf(Dog("a")) as List<Animal>
    println(an2.map { it.name })
    val an3 = listOf(Dog("a")) as Iterable<Animal>
    println(an3.map { it.name })
    val num = 5 as Number
    println(num.toInt())
    val anyv = listOf(1) as Any
    println(anyv)
    val mp = mapOf(1 to 2) as Map<Int, Int>?
    println(mp)
    val seq = sequenceOf(1) as Sequence<Int>
    println(seq.toList())
    val f = { x: Int -> x } as (Int) -> Int
    println(f(4))
    val es = mapOf(1 to 2).entries as Iterable<Map.Entry<Int, Int>>
    println(es.count())
    val es2 = mapOf(1 to 2).entries as Collection<Map.Entry<Int, Int>>
    println(es2.size)
    val w = listOf(1, 2) as List<Number>
    println(w)
    val wi = listOf(1, 2) as Iterable<Any>
    println(wi.joinToString())
    val ks = mapOf(1 to 2).keys as Iterable<Int>
    println(ks.first())
    val vs = mapOf(1 to 2).values as Iterable<Int>
    println(vs.first())
    val ar = arrayOf(1) as Array<Int>
    println(ar.size)
    val str: Any = "x"
    println(str as String)
}
