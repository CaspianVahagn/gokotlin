// P-661: the same references in fields, defaults, results, loops, SAM conversions; the receiver is read once, a receiver named `p0` is not hidden.
data class V(val x: Double) {
    fun <T> tag(t: T): String = "$t:$x"
}
fun V.scaled(k: Double) = V(x * k)
interface Factory<T> { fun create(n: Int): T; fun twice(n: Int): List<T> = listOf(create(n), create(n)) }
class Q private constructor(val n: Int) {
    override fun toString() = "Q$n"
    companion object : Factory<Q> { override fun create(n: Int) = Q(n); fun all(ns: List<Int>) = ns.map(::Q) }
}
interface Named { val name: String; fun hi() = "hi $name" }
class N(override val name: String) : Named
class Outer(val k: Int) {
    val f: (Int) -> Int = ::plusK
    val made: (Int) -> Outer = ::Outer
    fun plusK(n: Int) = n + k
}
fun Int.addTo(o: Int) = this + o
fun interface Conv { fun conv(s: String): Int }
fun use(c: Conv) = c.conv("42")
fun withDefault(f: (Double) -> V = ::V, g: (Double) -> V = V(3.0)::scaled) = f(1.0).x + g(2.0).x
val topRef: (Double) -> V = V(2.0)::scaled
val topMake = ::V
var topList = mutableListOf(1)
fun apply1(f: (Int) -> Boolean, n: Int) = f(n)
fun <T> firstOf(xs: List<T>, f: (List<T>) -> T): T = f(xs)
fun fail(n: Int): Int = throw IllegalStateException("fail$n")
fun <T> id(x: T) = x
sealed class S { data class A(val n: Int) : S(); data class B(val s: String) : S() }
fun main() {
    val p0 = V(5.0)
    println(listOf(1.0, 2.0).map(p0::scaled))
    val f: (Double) -> V = p0::scaled
    println(f(3.0))
    val p1 = 7
    val g: (Int) -> Int = p1::addTo
    println(g(1))
    println(listOf(1, 2).map(Q::create))
    println(listOf(1, 2).map(Q.Companion::create))
    println(listOf(1).map(Q::twice))
    println(Q.all(listOf(4)))
    println(listOf(N("a")).map(Named::hi))
    println(listOf(N("a")).map(Named::name))
    val o = Outer(10)
    println(o.f(1))
    println(o.made(3).k)
    println(use(String::toInt))
    println(use(String::length))
    println(withDefault())
    println(topRef(4.0))
    println(topMake(4.0))
    val add: (Int) -> Boolean = topList::add
    topList = mutableListOf(9)
    println(apply1(add, 2))
    println(topList)
    val loc = mutableListOf(1)
    val la: (Int) -> Boolean = loc::add
    println(la(5))
    println(loc)
    loc.add(6)
    val has: (Int) -> Boolean = loc::contains
    println(has(6))
    loc.add(8)
    println(has(8))
    println(firstOf(listOf(3, 4), List<Int>::first))
    println(firstOf(listOf(3, 4), List<Int>::last))
    println(listOf(1, 2).zip(listOf("a", "b"), ::Pair))
    println(listOf("m").map(::IllegalStateException).map { it.message })
    val es: (String) -> Exception = ::Exception
    try { throw es("boom") } catch (e: Exception) { println(e.message) }
    try { listOf(1).map(::fail) } catch (e: IllegalStateException) { println(e.message) }
    println(listOf(1, 2).map(S::A))
    val ss: List<(Int) -> S> = listOf(S::A)
    println(ss[0](3))
    println(listOf(3, 1, 2).sortedWith(::compareValues))
    println(listOf("b", "a").maxOfWith(naturalOrder(), String::reversed))
    println(listOf(1, 2).map(5::minus))
    println(listOf("a", "b").map("x"::plus))
    println(listOf("abc").map("abcd"::startsWith))
    println(listOf(1, 2).associateWith(Int::toDouble))
    println(generateSequence(1, 2::times).take(4).toList())
    println(sequenceOf(1, 2).map(Int::toString).toList())
    val tt: (Int) -> String = p0::tag
    println(tt(4))
    println(listOf(1, 2).let(::listOf))
    println(listOf(1, 2).map(::id))
    println(listOf(listOf(1, 2), listOf(3)).map(List<Int>::sum))
    println(listOf(listOf(1, 2), listOf(3)).flatMap(::id))
    val m = mutableMapOf("a" to 1)
    val get: (String) -> Int? = m::get
    m["b"] = 2
    println(get("b"))
    println(get("c"))
    val put: (String, Int) -> Int? = m::put
    println(put("a", 5))
    println(m["a"])
    val nn: String? = "q"
    println(nn?.let(::V2))
    var i = 0
    val fs = mutableListOf<(Double) -> V>()
    while (i < 2) { fs.add(V(i.toDouble() + 1)::scaled); i++ }
    println(fs.map { it(2.0) })
}
class V2(val s: String) { override fun toString() = "V2$s" }
