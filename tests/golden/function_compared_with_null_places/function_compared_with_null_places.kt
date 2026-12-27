// P-667: the same of members, parameters, captured variables, in conditions and beside values that are evaluated for their effect.

import kotlinx.coroutines.*
sealed interface Sh
class Ci(val r: Int) : Sh
enum class E { A }
@JvmInline value class V(val x: Int)
typealias F = (Int) -> Int
class C { val f: F = { it }; var g: F? = null; lateinit var h: F
  fun a() = f == null
  fun b() = h == null
  fun m() {}
}
fun eff(): Int { println("eff"); return 1 }
fun name(): String { println("name"); return "s" }
fun String.ext() = length
fun hof(f: F): Int { if (f == null) return 0; return f(2) }
fun g(f: F?): Boolean { if (f != null) { return f == null }; return true }
inline fun hofi(f: F): Int { return f(2) }
inline fun hofn(noinline f: F): Int { if (f == null) return 0; return f(2) }
inline fun <reified T> kind(x: Any?): String = if (x is T) "y" else "n"
fun main() {
    eff() == 1 && eff() == 2
    fun loc(x: Int) = x
    val a = ::loc
    if (a == null) println("null") else println("not")
    val b = ::loc
    val r = { println(b != null) }
    r()
    val c = "abc"::ext
    println(c != null)
    val d: suspend () -> Int = { 1 }
    println(d == null)
    val e = E.A; println(e == null)
    val v = V(3); println(v == null)
    val v2 = V(3); println(v2 != null)
    val u = 3u; println(u == null)
    val arr = arrayOf(1); println(arr == null)
    val ia = intArrayOf(1); println(ia != null)
    val m = mapOf(1 to 2); println(m == null)
    println(C().a()); try { println(C().b()) } catch (e: Exception) { println("not set") }
    println(C().g == null); println(C().f != null)
    println(hof { it * 2 }); println(hofi { it * 3 }); println(hofn { it * 4 }); println(g(null)); println(g { it })
    name() ?: "a"
    name() ?: println("z")
    val q = name() ?: "b"
    println(q)
    val x = eff(); println(x == null)
    val y = c; val yy = y == null
    println(C::m == null)
    val z: F = ::loc
    println(z == null && eff() == 1)
    val w: F = { it }
    println(w != null || eff() == 1)
    val k: F = { it }
    while (k == null) { println("never") }
    val aa: F = { it }
    println(if (aa == null) "n" else "v")
    val bb: F = { it }
    println("${bb == null}")
    val sh: Sh = Ci(1)
    when (sh) { is Ci -> println("ci") }
    println(kind<Ci>(Ci(2)) + kind<String>(eff()))
    val lam = { p: Int -> p + eff() }
    require(lam != null)
    val h1: () -> Unit = {}
    check(h1 != null) { "x" }
    val s1 = ::eff
    s1 ?: println("no")
    val s2 = ::eff
    s2?.let { println(it()) }
    val s3 = ::eff
    println(s3?.invoke() ?: 0)
    val s4 = ::eff
    println((s4 as Any?) == null)
    val s5 = ::eff
    println(s5!!())
}
