// A reference to a constructor or function with defaults is a lambda that an inline function takes in (`xs.map(::U)`); a reference to a member of an object initialises the object where it is made.
fun say(s: String): Int { println(s); return s.length }
object Loud { val n = say("Loud init"); fun hit(x: Int = 1) = x + n; val size: Int get() = n * 2 }
object Loud2 { val n = say("Loud2 init"); val size: Int get() = n * 2 }
object Loud3 { val n = say("Loud3 init") }
object Loud4 { val n = say("Loud4 init"); fun plain(x: Int) = x + n }
fun Loud3.ext(x: Int) = x * n
object Quiet { const val K = 3; fun hit(x: Int = 1) = x + K; val size: Int get() = K }
class C(val v: Int) { companion object { val base = say("C init"); fun of(x: Int) = C(x + base) } }
class D(val v: Int) { companion object { val base = say("D init"); fun of(x: Int, y: Int = 2) = D(x + base + y) } }
class U(val name: String, val n: Int = 3, val tag: String = "t") { override fun toString() = "$name$n$tag" }
class G<T>(val v: T, val w: Int = 7) { override fun toString() = "$v/$w" }
fun plus(a: Int, b: Int = 10) = a + b
fun total(vararg xs: Int) = xs.sum()
var seen = 0
fun note(x: Int, by: Int = 1): Int { seen += x * by; return seen }
data class P(val a: Int, val b: Int = next())
var counter = 0
fun next(): Int = ++counter
fun apply2(f: (Int) -> Int) = f(1) + f(2)
fun main() {
    val a: () -> Int = Loud::hit
    println("made a"); println(a())
    val b = Loud2::size
    println("made b"); println(b())
    val c = Loud3::ext
    println("made c"); println(c(2))
    val d = Loud4::plain
    println("made d"); println(d(2))
    val e: () -> Int = Quiet::hit
    println(e() + (Quiet::size)())
    val f = C::of
    println("made f"); println(f(1).v)
    val g: (Int) -> D = D::of
    println("made g"); println(g(1).v)
    println(listOf("a", "b").map(::U))
    println(listOf("a", "b").mapIndexed { i, s -> U(s, i) })
    println(listOf(1, 2).map(::G))
    println(listOf(1, 2).map(::plus))
    println(listOf(1, 2).zip(listOf(3, 4), ::plus))
    listOf(1, 2).forEach(::note)
    println(seen)
    println(listOf(1, 2).map(::P))
    println(counter)
    val mk: (String) -> U = ::U
    println(listOf("x").map(mk).first())
    println("${apply2(::plus)} ${apply2(::total)}")
    fun local(x: Int, y: Int = seen) = x * y
    println(listOf(1, 2).map(::local))
    println(listOf("q").associateWith(::U))
    println(listOf(3, 1).sortedBy(::plus))
    println(listOf(3, 1).filter { listOf(it).map(::plus).first() > 11 })
}
