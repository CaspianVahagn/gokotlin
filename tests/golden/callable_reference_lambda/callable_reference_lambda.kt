// P-661: the references without a Go function value are the lambda they stand for: bound extensions, constructors, generic members, functions of the standard library, `::limit`.
import kotlin.math.abs
import kotlin.math.sqrt

value class V(val x: Double, val y: Double = 1.0) {
    fun <T> tag(t: T): String = "$t:$x"
    companion object {
        fun of(d: Double) = V(d, d)
        fun scaledOf(d: Double, by: Double = 2.0) = V(d * by, d)
        val ZERO = V(0.0, 0.0)
    }
}
class P(val name: String, var age: Int = 7) {
    init { log += "P$name " }
    override fun toString() = "P($name, $age)"
    companion object Maker { var made = 0; fun make(n: String): P { made++; return P(n) } }
}
data class D<T>(val a: T, val b: Int)
class Box<T>(val v: T) { fun <R> with(r: R): Pair<T, R> = Pair(v, r) }
open class Base { open fun id() = "base"; companion object { fun of(n: Int) = "Base$n" } }
class Derived(val n: Int) : Base() { override fun id() = "derived$n" }
enum class Color { RED, GREEN }
object O { var hits = 0; fun hit(n: Int): Int { hits += n; return hits }; val label = "O" }
var log = ""
val limit = 3
var counter = 0
const val MAX = 9
val computed: Int get() = ++counter
fun V.scaled(k: Double) = V(x * k, y * k)
fun P.greet(o: String) = "$name greets $o"
fun String?.orDash(s: String): String = (this ?: "-") + s
fun <T> List<T>.second(): T = this[1]
fun <T, R> T.pairWith(r: R): Pair<T, R> = Pair(this, r)
fun make(): V { log += "make "; return V(2.0, 3.0) }
fun call(f: () -> Int) = f() + f()
inline fun calli(f: () -> Int) = f() + f()
fun <A, B> ap(a: A, f: (A) -> B): B = f(a)
inline fun <A, B> api(a: A, f: (A) -> B): B = f(a)
fun two(f: (Double, Double) -> V) = f(1.0, 2.0)
fun side(f: (Int) -> Unit) { f(1); f(2) }

fun main() {
    val v = V(1.0, 2.0)
    // bound extensions
    println(listOf(1.0, 2.0).map(v::scaled))
    println(listOf("a", "b").map(P("x")::greet))
    val ms = make()::scaled
    println(ms(1.0).toString() + ms(2.0) + log)
    var w = v
    val ws = w::scaled
    w = V(9.0, 9.0)
    println(ws(1.0))
    val n: String? = null
    println(listOf("a").map(n::orDash))
    println(listOf("a").map("b"::orDash))
    val sec = listOf(1, 2, 3)::second
    println(sec())
    val pw: (String) -> Pair<Int, String> = 5::pairWith
    println(pw("z"))
    println(ap(2.0, v::scaled))
    println(api(2.0, v::scaled))
    // companion members
    println(listOf(1.0).map(V::of))
    println(listOf(1.0).map(V.Companion::of))
    println(listOf(1.0).map((V)::of))
    val so: (Double) -> V = V::scaledOf
    println(so(3.0))
    println(listOf("p", "q").map(P::make).toString() + P.made)
    println(listOf("p").map(P.Maker::make))
    println(ap(4, Base::of))
    val zero = V.Companion::ZERO
    println(zero())
    // constructors
    println(two(::V))
    println(listOf(5.0).map(::V))
    println(listOf("s", "t").map(::P))
    println(listOf(1, 2).zip(listOf(3, 4), ::D))
    println(ap("g", ::Box).v)
    val bases: List<Base> = listOf(1, 2).map(::Derived)
    println(bases.map(Base::id))
    val mk: (Int) -> Base = ::Derived
    println(mk(3).id())
    println(log)
    // generic members
    println(listOf(1, 2).map(v::tag))
    println(listOf("k").map(Box(1)::with))
    // stdlib
    listOf(1, 2).forEach(::println)
    listOf("a", null).forEach(::println)
    listOf(1.5, 2.0).forEach(::println)
    listOf('c').forEach(::println)
    listOf(v).forEach(::println)
    side(::println)
    println(listOf(1.0f, 4.0f).map(::sqrt))
    println(listOf("a", "b").map(String::uppercase))
    println(listOf(" a ", "b").map(String::trim))
    println(listOf("1", "x").map(String::toIntOrNull))
    println(listOf(-1, 2).map(::abs))
    println(listOf(1, 2, 3).reduce(Int::plus))
    println(listOf(3, 5).reduce(::maxOf))
    println(listOf("a", "").filter(String::isNotEmpty))
    println(listOf(listOf(1), listOf(2, 3)).map(List<Int>::size))
    println(listOf(1, 2, 3).filter(setOf(1, 3)::contains))
    val target = mutableListOf<Int>()
    listOf(1, 2).forEach(target::add)
    println(target)
    val sb = StringBuilder()
    listOf("x", "y").forEach(sb::append)
    println(sb)
    println(listOf(1, 2).map(Int::toString))
    println(listOf("b", "a").sortedWith(String::compareTo))
    println("abc".map(Char::code))
    // properties
    println(call(::limit) + calli(::limit))
    println(call(::computed) + calli(::computed))
    counter = 10
    val c = ::counter
    counter = 20
    println(c())
    println(call(::MAX))
    println(call(O::hits))
    println(listOf(1, 2).map(O::hit))
    println(call(O::hits))
    val lab = O::label
    println(lab())
    // enum
    println(listOf("RED").map(Color::valueOf))
    println(Color.entries.map(Color::name))
    val p0 = 10.0
    val f: (Double) -> V = V(p0)::scaled
    println(f(p0))
    println(listOf(1.0).map { it -> listOf(it).map(V(it)::scaled) })
}
