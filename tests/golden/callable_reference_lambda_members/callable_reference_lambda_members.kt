// P-661: references in classes, to lazy and lateinit properties, extension properties, collection members, functions with a Unit or Nothing result.
class Outer(val k: Int) {
    val tag = "t$k"
    private fun secret(n: Int) = n * k
    fun all(ns: List<Int>) = ns.map(::secret) + ns.map(this::times2)
}
fun Outer.times2(n: Int) = n * 2 * k
open class Shape(val s: String) { init { trace += "S" }; open fun area() = 1 }
class Sq(f: (String) -> Shape = ::Shape) : Shape(f("q").s) { override fun area() = 4 }
var trace = ""
lateinit var late: String
val lz by lazy { trace += "L"; 5 }
var set = 1
    get() = field + 1
var String.first2: String
    get() = this.take(2)
    set(v) { trace += v }
val <T> List<T>.lastOne: T get() = this[size - 1]
fun logs(s: String) { trace += s }
fun bad(s: String): Nothing = throw IllegalArgumentException(s)
fun <T> run1(f: () -> T): T = f()
fun <A, B> on(a: A, f: (A) -> B): B = f(a)
fun <A, B, C> on2(a: A, b: B, f: (A, B) -> C): C = f(a, b)
fun act(a: String, f: (String) -> Unit) = f(a)
fun act0(f: () -> Unit) = f()
fun vsum(vararg n: Int) = n.sum()
fun chain(n: Int): (Int) -> Int = if (n > 0) n::plus else n::minus
interface Op { fun op(n: Int): Int }
class Dbl : Op { override fun op(n: Int) = n * 2 }
fun <T : Op> viaBound(t: T, n: Int): Int = on(n, t::op)
fun <T : Comparable<T>> biggest(xs: List<T>, m: T) = xs.map(m::compareTo).map { it > 0 }
fun <T> texts(xs: List<T>) = xs.map(Any?::toString)
fun main() {
    val o = Outer(5)
    println(o.all(listOf(1, 2)))
    println(Sq().area().toString() + trace)
    println(on("z", ::Sq2).area())
    late = "x"
    val l = ::late
    late = "y"
    println(l())
    val z = ::lz
    println(trace)
    println(z() + z())
    println(trace)
    println(run1(::set))
    println(listOf("abc").map(String::first2))
    println(run1("xyz"::first2))
    println(run1(listOf(1, 9)::lastOne))
    act("A", ::logs)
    listOf("B", "C").forEach(::logs)
    println(trace)
    try { act("no", ::bad) } catch (e: IllegalArgumentException) { println(e.message) }
    try { listOf("e").forEach(::error) } catch (e: IllegalStateException) { println(e.message) }
    val xs = mutableListOf(1, 2)
    act0(xs::clear)
    println(xs)
    println(on(intArrayOf(1, 2), ::vsum))
    println(chain(3)(4) + chain(-3)(4))
    println(viaBound(Dbl(), 4))
    println(biggest(listOf(1, 5), 3))
    println(texts(listOf(1, null, "s")))
    println(listOf(1, 2).map(Int::toLong).map(Long::inc))
    println(listOf(true, false).map(Boolean::not))
    println(on2("abc", 1, String::get))
    println(mapOf("a" to 1).map(Map.Entry<String, Int>::value))
    println(mapOf("a" to 1).entries.map(Map.Entry<String, Int>::key))
    println(listOf(1 to "x").map(Pair<Int, String>::second))
    println(listOf(1, 2).map(Any::toString))
    println(on2(1, 4, Int::compareTo))
    println(listOf("a b").map(String::length))
    println(listOf('a', 'b').map(Char::uppercaseChar))
    println(listOf("x=1").map { it.split("=") }.map(List<String>::first))
    println(run1(::StringBuilder).append("q"))
    println(on(3, ::IntArray).size)
    println(run1<List<Int>>(::emptyList))
    println(run1<MutableList<Int>>(::mutableListOf))
    class Local(val n: Int) { val sum = n + 1; override fun toString() = "Local$sum" }
    println(listOf(1).map(::Local))
    xs.add(3)
    println(listOf(1).map(::Local))
    fun loc(n: Int) = n + xs.size
    println(listOf(1).map(::loc))
    println(listOf(1, 2, 3).fold(0, Int::plus))
    println(listOf(1, 2, 3).runningFold(1, Int::times))
    println(listOf(4, 2).sortedBy(Int::unaryMinus))
    println(listOf("bb", "a").minByOrNull(String::length))
    println(listOf(1, 2).joinToString("-", transform = Int::toString))
    val q: String? = null
    println(q?.let(String::length))
    println(q.let(String?::isNullOrEmpty))
    println(o.run(Outer::tag))
    println(with(o, Outer::tag))
    println("s".also(::println))
    println((1..3).map(3::minus))
    println(sequenceOf("a").map(::Shape).map(Shape::s).toList())
    println(listOf(1.5).map(Double::toInt))
    val when1: (Int, Int) -> Int = when (xs.size) { 1 -> Int::plus; else -> Int::minus }
    println(when1(5, 3))
    println(arrayOf("p").map("q"::plus))
}
fun Sq2(s: String) = Sq({ Shape(it + s) })
