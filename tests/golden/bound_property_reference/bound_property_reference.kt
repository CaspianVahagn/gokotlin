// P-644: a bound reference to a property, `v::x`, and one that needs an adapter, `v::show` as `() -> String`, read their receiver once.
value class V(val x: Double, val y: Double) {
    fun self(): String = take(::show) + takeP(this::x) + takePI(::sum)
    val sum: Double get() = x + y
    fun show(prefix: String = "<", vararg xs: Int): String = "$prefix$x,$y ${xs.size}"
}
class C(var x: Double) {
    fun self(): String = take(::show) + takeP(this::x)
    val sum: Double get() = x + 1
    fun show(prefix: String = "<", vararg xs: Int): String = "$prefix$x ${xs.size}"
    fun add(d: Double): Double { x += d; return x }
}
var made = 0
fun mk(): C { made++; return C(made.toDouble()) }
fun V.ext(k: Int): Double = x * k
fun C.ext(k: Int): Double = x * k
object O { fun f(k: Int) = k + 1 }
fun take(f: () -> String) = f() + f()
inline fun takeI(f: () -> String) = f() + f()
fun takeP(f: () -> Double) = f() + f()
inline fun takePI(f: () -> Double) = f() + f()
val topS: () -> String = V(7.0, 7.0)::show
val topX: () -> Double = V(7.0, 7.0)::x
fun main() {
    println(topS() + topX())
    val v = V(1.0, 2.0)
    val c = C(1.0)
    val a: () -> Double = c::x
    c.x = 5.0
    println(a())
    var w = v
    val wx: () -> Double = w::x
    val wy = w::y
    val wsh: (String) -> String = { p: String -> p }
    w = V(8.0, 9.0)
    println(wx() + wy())
    println(wsh(w.show()))
    val mx: () -> Double = mk()::x
    println(mx() + mx() + made)
    val ms: () -> String = mk()::show
    println(ms() + ms() + made)
    val vx = V::x
    println(vx(v))
    println(take(v::show) + takeI(v::show) + takeI(mk()::show) + takeP(v::x) + takePI(v::x) + takePI(w::x) + takePI(mk()::sum))
    val nn: V? = if (made > 0) v else null
    if (nn != null) println(take(nn::show) + takeP(nn::y))
    println(takeP((if (made > 100) v else w)::x))
    println(take((if (made > 100) v else w)::show))
    println(nn?.let { takeP(it::y) })
    for (q in listOf(v, w)) { val f: () -> String = q::show; println(f()) }
    val fs = listOf(v, w).map { it::x }
    println(fs.map { it() })
    println(c.self() + v.self())
    println((v::x)())
    println((v::sum)())
    println((c::sum)())
    val s: () -> String = c::show
    println(s())
    val u: (Double) -> Unit = c::add
    u(1.0)
    println(c.x)
}
