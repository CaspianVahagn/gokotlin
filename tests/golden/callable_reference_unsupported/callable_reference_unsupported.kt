// P-644: the references that stay reported: a bound extension, a stdlib function that is no plain Go function, a companion or top-level property, a comparison.
import kotlin.math.sqrt
import kotlin.reflect.KProperty1
value class V(val x: Double, val y: Double) {
    fun show(p: String = "<"): String = p + x
    fun <T> tag(t: T): String = "$t"
    companion object { fun of(d: Double) = V(d, d) }
}
fun V.scaled(k: Double) = V(x * k, y * k)
val limit = 3
object O { fun f(k: Int) = k }
fun pick(p: KProperty1<V, Double>, v: V) = p(v)
fun main() {
    val v = V(1.0, 2.0)
    println(pick(V::x, v))
    println(listOf(1.0).map(v::scaled))
    println(listOf(1.0f).map(::sqrt))
    println(listOf(1).map(O::f))
    println(listOf(1.0).map(V::of))
    println(listOf(1.0).map(V.Companion::of))
    val l: () -> Int = ::limit
    println(l())
    println(listOf(1, 2).map(v::tag))
    val xs = listOf(v::x)
    println(xs.contains(v::x))
    println(listOf(1.0).zip(listOf(2.0), ::V))
    println(listOf("a").map(String::uppercase))
}
