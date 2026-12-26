enum class Color { RED, BLUE }
object Loud { init { println("Loud") } }
object Other { init { println("Other") }; val v = 2 }
object Third { init { println("Third") } }
class H { companion object { init { println("H") }; val N = 3 } }
class K { companion object { init { println("K") } } }
class L { companion object { val N = make() } }
class M { companion object { val P = 3; const val C = 4 } }
object Quiet
fun make(): Int { println("make"); return 1 }
val top = make()
inline fun u(c: Color): Int = 5
inline fun a(c: Any?): Int = 5
inline fun w(skip: Boolean, c: Color): Int { if (skip) return 0; println(c); return 1 }
inline fun v(vararg c: Color): Int = 2
inline fun Color.ext(): Int = 6
inline fun d(c: Color = Color.BLUE): Int = 7
inline fun two(c: Color, d: Color) { println(d) }
fun pick(): Color { println("pick"); return Color.BLUE }
object Disc { init { println("Disc") } }
class J { companion object { init { println("J") } } }
fun main() {
    println(u(Color.RED))
    println(w(true, Color.RED))
    println(w(false, Color.RED))
    println(v(Color.RED, Color.BLUE))
    println(v(Color.RED, pick()))
    println(Color.RED.ext())
    println(d())
    two(Color.RED, Color.BLUE)
    println("1")
    println(a(Loud))
    println(a(Loud))
    println("2")
    println(a(Other.v))
    println("3")
    Third.let { println("in") }
    println("4")
    println(a(H))
    println("5")
    println(a(K))
    println("6")
    println(a(H.N))
    println(a(L.N))
    println("7")
    println(a(M.P))
    println(a(M.C))
    println(a(Quiet))
    println(a(top))
    println(a(make()))
    println(a(Color.entries))
    println(u(Color.valueOf("RED")))
    val xs = listOf(1)
    try { println(a(xs[5])) } catch (e: IndexOutOfBoundsException) { println("oob") }
    println(a(pick().name))
    println(a(Color.BLUE.ordinal))
    println("8")
    Disc
    J
    Disc
}
