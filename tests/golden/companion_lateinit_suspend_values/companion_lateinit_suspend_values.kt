// P-701: a lateinit var of a companion object is written, read and asked for isInitialized; a value of a suspend function type is called
import kotlinx.coroutines.runBlocking
class Q { companion object { lateinit var t: String; lateinit var xs: List<Int>; fun ready() = ::t.isInitialized } 
  fun ready2() = ready() }
class Eager { companion object { init { println("Eager starts") }; lateinit var u: String; lateinit var own: Eager; private lateinit var hidden: StringBuilder
  fun ready() = ::u.isInitialized; fun hide(s: String) { hidden = StringBuilder().append(s) }; fun shown() = hidden.append("!").toString() } 
  fun test() = ready(); val name = "e" }
interface I { companion object { lateinit var z: String } }
enum class E { A; companion object { lateinit var w: Any } }
object O { lateinit var t: String }
open class Shape(val n: Int) { override fun toString() = "Shape $n" }
class Sq : Shape(4)
suspend fun use(f: suspend (Long?) -> Unit, n: Long) { f(n); f(null); f(4L) }
fun <F : () -> Unit> keep(f: F): F = f
fun main() = runBlocking<Unit> {
    println(Q.ready()); println(Q().ready2())
    try { println(Q.t) } catch (e: UninitializedPropertyAccessException) { println(e.message) }
    Q.t = "q"; Q.xs = listOf(1); println(Q.t + Q.xs); println(Q.ready()); println(Q().ready2()); Q.t += "r"; println(Q.t.length)
    println("before")
    println(Eager.ready()); try { println(Eager.u) } catch (e: Exception) { println(e.message) }
    Eager.u = "u"; println(Eager.u); println(Eager.ready()); Eager.own = Eager(); println(Eager.own.name); println(Eager.own.test())
    try { Eager.shown() } catch (e: Exception) { println(e.message) }; Eager.hide("h"); println(Eager.shown())
    I.z = "z"; println(I.z); E.w = 3; println(E.w); O.t = "o"; println(O.t); with(Q) { t = "w"; println(t) }
    val g = Q.Companion::t; println(g())
    val f: suspend (Long?) -> Unit = { println(it) }
    val n = 7L
    f(n); f(4L); f(null); f.invoke(n); use(f, 9L); use({ println("lit $it") }, 1L)
    val a: suspend (Any?) -> String = { "any $it" }; println(a(3)); println(a(n)); val ni: Int? = 5; println(a(ni)); println(a(null))
    val s: suspend (Shape?) -> Unit = { println(it) }; val sq: Sq? = null; s(sq); s(Sq())
    val l: suspend (List<Any>, Double?) -> Unit = { x, d -> println("$x $d") }; l(listOf(1, 2), 2.0); l(listOf("a"), null)
    val maybe: (suspend (Long?) -> Unit)? = f; maybe?.invoke(n)
    val r: suspend Int.(Long?) -> Long = { v -> this + (v ?: 0L) }; println(3.r(n)); println(3.r(null))
    keep { println("kept") }
}
